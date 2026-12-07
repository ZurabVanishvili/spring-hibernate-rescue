package io.github.zurabvanishvili.rescue.product;

import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.github.zurabvanishvili.rescue.support.SqlCapture;
import io.github.zurabvanishvili.rescue.support.SqlCaptureConfig;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for D5: POST /products/bulk must insert with JDBC batches (batch_size 50), not row by row.
 */
@Import(SqlCaptureConfig.class)
class ProductBulkBatchingIT extends IntegrationTest {

    private static final int ROWS = 200;

    @Autowired
    DataSeeder seeder;

    @Autowired
    SqlCapture sql;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(0));
    }

    @Test
    void bulkImportIsSentInJdbcBatches() {
        List<Map<String, Object>> products = IntStream.rangeClosed(1, ROWS)
                .mapToObj(i -> Map.<String, Object>of("sku", "BATCH-" + i, "name", "Batch product " + i,
                        "price", "3.50", "stock", 10))
                .toList();
        sql.reset();

        given().contentType(ContentType.JSON).body(Map.of("products", products))
                .when().post("/products/bulk")
                .then().statusCode(201);

        List<SqlCapture.Execution> inserts = sql.executions().stream()
                .filter(execution -> execution.isInsertInto("products")).toList();
        assertThat(inserts).as("INSERT executions").allMatch(SqlCapture.Execution::batch);
        assertThat(inserts).as("one executeBatch per 50 rows").hasSize(ROWS / 50);
        assertThat(inserts.stream().mapToInt(SqlCapture.Execution::batchSize).sum()).isEqualTo(ROWS);
    }

    @Test
    void generatedIdsDoNotCollideWithSeededProducts() {
        int seededMaxId = jdbc.queryForObject("select max(id) from products", Integer.class);

        given().contentType(ContentType.JSON)
                .body(Map.of("products", List.of(Map.of("sku", "BATCH-X", "name", "One", "price", "1.00", "stock", 1))))
                .when().post("/products/bulk")
                .then().statusCode(201);

        assertThat(jdbc.queryForObject("select id from products where sku = 'BATCH-X'", Integer.class))
                .isGreaterThan(seededMaxId);
    }
}
