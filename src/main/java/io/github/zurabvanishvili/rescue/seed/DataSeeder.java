package io.github.zurabvanishvili.rescue.seed;

import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Deterministic synthetic data generator. Writes straight to PostgreSQL with COPY (not through the API or JPA)
 * so 100k orders can be loaded in seconds. All existing rows are removed first.
 */
@Component
public class DataSeeder {

    private static final String[] FIRST_NAMES = {"Avery", "Blake", "Casey", "Devon", "Emery", "Finley", "Harper",
            "Jordan", "Kendall", "Logan", "Morgan", "Parker", "Quinn", "Reese", "Rowan", "Sawyer", "Taylor", "Skyler"};
    private static final String[] LAST_NAMES = {"Ashford", "Brightwater", "Calloway", "Dunmore", "Ellery", "Fairbank",
            "Glenwood", "Hollis", "Ivers", "Kestrel", "Lindqvist", "Marlow", "Northcott", "Oakridge", "Pembrook"};
    private static final String[] ADJECTIVES = {"Compact", "Classic", "Rugged", "Slim", "Smart", "Quiet", "Portable",
            "Heavy-duty", "Modular", "Wireless"};
    private static final String[] NOUNS = {"Desk Lamp", "Kettle", "Backpack", "Monitor Stand", "Keyboard", "Speaker",
            "Water Bottle", "Notebook", "Chair Cushion", "Power Bank", "Headset", "Toolbox"};
    private static final String[] STATUSES = {"PLACED", "PAID", "PAID", "SHIPPED", "SHIPPED", "SHIPPED", "CANCELLED"};
    private static final Instant FIRST_ORDER = Instant.parse("2025-01-01T00:00:00Z");
    private static final long ONE_YEAR_SECONDS = 365L * 24 * 3600;
    private static final int FLUSH_BYTES = 1 << 20;

    private final DataSource dataSource;

    public DataSeeder(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public SeedResult seed(SeedSpec spec) {
        long start = System.nanoTime();
        SplittableRandom random = new SplittableRandom(spec.randomSeed());
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);
            execute(connection, "truncate table order_lines, orders, products, customers restart identity");
            PGConnection pg = connection.unwrap(PGConnection.class);

            try (Copy copy = new Copy(pg, "customers (id, name, email)")) {
                for (int id = 1; id <= spec.customers(); id++) {
                    String name = pick(random, FIRST_NAMES) + " " + pick(random, LAST_NAMES);
                    copy.row(id, name, "customer" + id + "@example.test");
                }
            }

            BigDecimal[] prices = new BigDecimal[spec.products() + 1];
            try (Copy copy = new Copy(pg, "products (id, sku, name, price, stock)")) {
                for (int id = 1; id <= spec.products(); id++) {
                    prices[id] = BigDecimal.valueOf(random.nextInt(100, 50_000), 2);
                    String name = pick(random, ADJECTIVES) + " " + pick(random, NOUNS);
                    copy.row(id, "SKU-%06d".formatted(id), name, prices[id], random.nextInt(100, 10_000));
                }
            }

            // One connection can run only one COPY at a time, and lines need their orders first:
            // write orders while collecting the lines, then copy the lines.
            int lineId = 0;
            List<Object[]> lineRows = new ArrayList<>();
            try (Copy orders = new Copy(pg, "orders (id, customer_id, status, total, created_at)")) {
                for (int id = 1; id <= spec.orders(); id++) {
                    int customerId = random.nextInt(1, spec.customers() + 1);
                    Instant createdAt = FIRST_ORDER.plusSeconds(random.nextLong(ONE_YEAR_SECONDS));
                    String status = pick(random, STATUSES);
                    int lineCount = random.nextInt(1, 6);
                    BigDecimal total = BigDecimal.ZERO;
                    for (int i = 0; i < lineCount; i++) {
                        int productId = random.nextInt(1, spec.products() + 1);
                        int quantity = random.nextInt(1, 5);
                        total = total.add(prices[productId].multiply(BigDecimal.valueOf(quantity)));
                        lineRows.add(new Object[]{++lineId, id, productId, quantity, prices[productId]});
                    }
                    orders.row(id, customerId, status, total, createdAt);
                }
            }
            try (Copy lines = new Copy(pg, "order_lines (id, order_id, product_id, quantity, unit_price)")) {
                for (Object[] row : lineRows) {
                    lines.row(row);
                }
            }

            for (String table : new String[]{"customers", "products", "orders", "order_lines"}) {
                execute(connection, "select setval(pg_get_serial_sequence('" + table + "', 'id'), "
                        + "(select coalesce(max(id), 0) + 1 from " + table + "), false)");
            }
            // Never move product_seq backwards: a running app may still hold a pooled block of ids from it.
            execute(connection, "select setval('product_seq', greatest((select coalesce(max(id), 0) + 1 from products),"
                    + " (select last_value from product_seq)))");
            execute(connection, "analyze customers, products, orders, order_lines");
            return new SeedResult(spec.customers(), spec.products(), spec.orders(), lineId,
                    (System.nanoTime() - start) / 1_000_000);
        } catch (SQLException e) {
            throw new IllegalStateException("Seeding failed", e);
        }
    }

    private static String pick(SplittableRandom random, String[] values) {
        return values[random.nextInt(values.length)];
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** Streams rows in PostgreSQL COPY text format, flushing every ~1 MiB. */
    private static final class Copy implements AutoCloseable {

        private final CopyIn copyIn;
        private final StringBuilder buffer = new StringBuilder(FLUSH_BYTES + 1024);

        Copy(PGConnection connection, String target) throws SQLException {
            this.copyIn = connection.getCopyAPI().copyIn("copy " + target + " from stdin");
        }

        void row(Object... values) throws SQLException {
            for (int i = 0; i < values.length; i++) {
                if (i > 0) {
                    buffer.append('\t');
                }
                buffer.append(values[i]);
            }
            buffer.append('\n');
            if (buffer.length() >= FLUSH_BYTES) {
                flush();
            }
        }

        private void flush() throws SQLException {
            byte[] bytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
            copyIn.writeToCopy(bytes, 0, bytes.length);
            buffer.setLength(0);
        }

        @Override
        public void close() throws SQLException {
            flush();
            copyIn.endCopy();
        }
    }
}
