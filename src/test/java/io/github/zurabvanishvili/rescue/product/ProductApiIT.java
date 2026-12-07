package io.github.zurabvanishvili.rescue.product;

import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

class ProductApiIT extends IntegrationTest {

    @Autowired
    DataSeeder seeder;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(0));
    }

    @Test
    void bulkCreatesProducts() {
        given().contentType(ContentType.JSON)
                .body(Map.of("products", List.of(
                        product("BULK-1", "Slim Kettle", "19.99", 5),
                        product("BULK-2", "Quiet Speaker", "49.00", 7))))
                .when().post("/products/bulk")
                .then().statusCode(201).body("created", equalTo(2));

        Long id = jdbc.queryForObject("select id from products where sku = 'BULK-2'", Long.class);
        given().when().get("/products/{id}", id)
                .then().statusCode(200)
                .body("sku", equalTo("BULK-2"))
                .body("stock", equalTo(7))
                .body("price", equalTo(49.0f));
    }

    @Test
    void newProductsDoNotCollideWithSeededIds() {
        int before = jdbc.queryForObject("select count(*) from products", Integer.class);

        given().contentType(ContentType.JSON)
                .body(Map.of("products", List.of(product("BULK-3", "Rugged Toolbox", "12.50", 1))))
                .when().post("/products/bulk")
                .then().statusCode(201);

        assertThat(jdbc.queryForObject("select count(*) from products", Integer.class)).isEqualTo(before + 1);
    }

    @Test
    void rejectsInvalidProductsWithProblemDetail() {
        given().contentType(ContentType.JSON)
                .body(Map.of("products", List.of(product("", "No SKU", "-1.00", 1))))
                .when().post("/products/bulk")
                .then().statusCode(400)
                .contentType("application/problem+json");
    }

    @Test
    void rejectsDuplicateSkuWithConflict() {
        given().contentType(ContentType.JSON)
                .body(Map.of("products", List.of(product("SKU-000001", "Duplicate", "1.00", 1))))
                .when().post("/products/bulk")
                .then().statusCode(409)
                .body("type", equalTo("/problems/data-conflict"));
    }

    @Test
    void unknownProductIsNotFound() {
        given().when().get("/products/{id}", 999_999)
                .then().statusCode(404)
                .body("type", equalTo("/problems/not-found"));
    }

    private static Map<String, Object> product(String sku, String name, String price, int stock) {
        return Map.of("sku", sku, "name", name, "price", price, "stock", stock);
    }
}
