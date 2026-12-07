package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.github.zurabvanishvili.rescue.support.SqlCapture;
import io.github.zurabvanishvili.rescue.support.SqlCaptureConfig;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Locale;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

/**
 * Regression test for D4: GET /orders must page and sort in PostgreSQL, loading only the requested page.
 */
@Import(SqlCaptureConfig.class)
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class OrderListPagingIT extends IntegrationTest {

    private static final int ORDERS = 300;

    @Autowired
    DataSeeder seeder;

    @Autowired
    SqlCapture sql;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(ORDERS));
    }

    @Test
    void loadsOnlyTheRequestedPageFromTheDatabase() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        sql.reset();

        given().queryParam("page", 3).queryParam("size", 20).queryParam("sort", "total,desc")
                .when().get("/orders")
                .then().statusCode(200)
                .body("content", hasSize(20))
                .body("totalElements", equalTo(ORDERS));

        assertThat(statistics.getEntityStatistics(Order.class.getName()).getLoadCount())
                .as("Order entities loaded for one page of 20").isEqualTo(20);
        assertThat(sql.sql()).as("SQL executed").anySatisfy(statement -> assertThat(statement.toLowerCase(Locale.ROOT))
                .contains("from orders").containsAnyOf(" offset ", " fetch first ", " limit "));
    }

    @Test
    void deepPageMatchesDatabaseOrdering() {
        List<String> expected = jdbc.queryForList(
                "select id::text from orders order by created_at desc, id desc offset 60 limit 20", String.class);

        List<Integer> ids = given().queryParam("page", 3).queryParam("size", 20)
                .when().get("/orders")
                .then().statusCode(200)
                .extract().path("content.id");

        assertThat(ids).map(String::valueOf).containsExactlyElementsOf(expected);
    }

    @Test
    void sortColumnsAreIndexed() {
        List<String> indexes = jdbc.queryForList(
                "select indexdef from pg_indexes where tablename = 'orders'", String.class);

        assertThat(indexes).anySatisfy(def -> assertThat(def).contains("(created_at, id)"));
        assertThat(indexes).anySatisfy(def -> assertThat(def).contains("(total, id)"));
    }
}
