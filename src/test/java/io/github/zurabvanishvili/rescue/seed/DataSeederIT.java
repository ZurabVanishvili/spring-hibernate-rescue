package io.github.zurabvanishvili.rescue.seed;

import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class DataSeederIT extends IntegrationTest {

    private static final String CHECKSUM = """
            select md5(string_agg(o.id || ':' || o.customer_id || ':' || o.total || ':' || o.created_at
                                  || ':' || l.product_id || ':' || l.quantity, ',' order by l.id))
            from orders o join order_lines l on l.order_id = o.id
            """;

    @Autowired
    DataSeeder seeder;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sameSpecProducesIdenticalData() {
        SeedSpec spec = SeedSpec.forOrders(500);

        SeedResult first = seeder.seed(spec);
        String firstChecksum = jdbc.queryForObject(CHECKSUM, String.class);
        seeder.seed(spec);
        String secondChecksum = jdbc.queryForObject(CHECKSUM, String.class);

        assertThat(secondChecksum).isEqualTo(firstChecksum);
        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isEqualTo(500);
        assertThat(jdbc.queryForObject("select count(*) from order_lines", Integer.class))
                .isEqualTo(first.orderLines());
    }

    @Test
    void orderTotalsMatchTheirLines() {
        seeder.seed(SeedSpec.forOrders(200));

        Integer mismatches = jdbc.queryForObject("""
                select count(*) from orders o
                where o.total <> (select sum(l.quantity * l.unit_price) from order_lines l where l.order_id = o.id)
                """, Integer.class);

        assertThat(mismatches).isZero();
    }
}
