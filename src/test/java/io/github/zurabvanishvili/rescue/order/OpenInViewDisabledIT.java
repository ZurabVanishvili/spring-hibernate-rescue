package io.github.zurabvanishvili.rescue.order;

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
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;

/**
 * Regression test for D2: with Open Session In View disabled, every endpoint must still render its response,
 * i.e. nothing may rely on lazy loading after the service transaction has ended.
 */
@Import(SqlCaptureConfig.class)
@TestPropertySource(properties = "spring.jpa.open-in-view=false")
class OpenInViewDisabledIT extends IntegrationTest {

    @Autowired
    DataSeeder seeder;

    @Autowired
    SqlCapture sql;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(50));
    }

    @Test
    void orderDetailsRenderWithExplicitFetchPlan() {
        sql.reset();

        given().when().get("/orders/{id}", 10)
                .then().statusCode(200)
                .body("customerName", not(emptyOrNullString()))
                .body("lines.sku", everyItem(not(emptyOrNullString())));

        assertThat(sql.count()).as("statements for GET /orders/{id}: %s", sql.sql()).isEqualTo(1);
    }

    @Test
    void orderListRenders() {
        given().queryParam("size", 10).when().get("/orders")
                .then().statusCode(200)
                .body("content", hasSize(10))
                .body("content.customerName", everyItem(not(emptyOrNullString())));
    }

    @Test
    void placedOrderRenders() {
        given().contentType(ContentType.JSON)
                .body(Map.of("customerId", 2, "lines", List.of(Map.of("productId", 5, "quantity", 1))))
                .when().post("/orders")
                .then().statusCode(201)
                .body("lines[0].sku", not(emptyOrNullString()));
    }
}
