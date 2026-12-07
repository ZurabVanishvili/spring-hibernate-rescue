package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for D3: concurrent orders for the same product must never lose a stock decrement.
 */
class ConcurrentStockDecrementIT extends IntegrationTest {

    private static final int INITIAL_STOCK = 1_000;
    private static final int REQUESTS = 48;
    private static final int THREADS = 16;

    @Autowired
    DataSeeder seeder;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(10));
        jdbc.update("update products set stock = ? where id = 1", INITIAL_STOCK);
    }

    @Test
    void concurrentOrdersDoNotLoseStockUpdates() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Future<Response>> futures = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return given().contentType(ContentType.JSON)
                        .body(Map.of("customerId", 1, "lines", List.of(Map.of("productId", 1, "quantity", 1))))
                        .when().post("/orders");
            }));
        }
        start.countDown();

        int created = 0;
        for (Future<Response> future : futures) {
            Response response = future.get();
            assertThat(response.statusCode()).as(response.asString()).isIn(201, 409);
            if (response.statusCode() == 201) {
                created++;
            } else {
                assertThat(response.jsonPath().getString("type")).isEqualTo("/problems/concurrent-update");
            }
        }
        pool.shutdown();

        int finalStock = jdbc.queryForObject("select stock from products where id = 1", Integer.class);
        int unitsOrdered = jdbc.queryForObject(
                "select coalesce(sum(quantity), 0) from order_lines where product_id = 1 and order_id > 10",
                Integer.class);
        assertThat(created).isPositive();
        assertThat(unitsOrdered).isEqualTo(created);
        assertThat(INITIAL_STOCK - finalStock)
                .as("stock decrement must equal units sold (%d orders created)", created)
                .isEqualTo(unitsOrdered);
    }
}
