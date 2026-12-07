package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.github.zurabvanishvili.rescue.support.SqlCapture;
import io.github.zurabvanishvili.rescue.support.SqlCaptureConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;

/**
 * Regression test for D1: GET /orders must not issue one query per order, customer or product (N+1).
 */
@Import(SqlCaptureConfig.class)
class OrderListStatementCountIT extends IntegrationTest {

    @Autowired
    DataSeeder seeder;

    @Autowired
    SqlCapture sql;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(200));
    }

    @Test
    void statementCountDoesNotGrowWithPageSize() {
        int smallPage = statementsFor(5);
        int largePage = statementsFor(50);

        assertThat(largePage).as("statements for a page of 50: %s", sql.sql()).isEqualTo(smallPage);
        assertThat(largePage).as("statements for a page of 50: %s", sql.sql()).isLessThanOrEqualTo(3);
    }

    private int statementsFor(int pageSize) {
        sql.reset();
        given().queryParam("size", pageSize).when().get("/orders")
                .then().statusCode(200).body("content", hasSize(pageSize));
        return sql.count();
    }
}
