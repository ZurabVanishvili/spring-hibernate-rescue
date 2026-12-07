package io.github.zurabvanishvili.rescue.order;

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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;

class OrderApiIT extends IntegrationTest {

    @Autowired
    DataSeeder seeder;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        seeder.seed(SeedSpec.forOrders(45));
    }

    @Test
    void listsFirstPageNewestFirstWithCustomerAndLines() {
        List<String> expectedIds = jdbc.queryForList(
                "select id::text from orders order by created_at desc, id desc limit 20", String.class);

        List<Integer> ids = given().when().get("/orders")
                .then().statusCode(200)
                .body("content", hasSize(20))
                .body("page", equalTo(0))
                .body("size", equalTo(20))
                .body("totalElements", equalTo(45))
                .body("totalPages", equalTo(3))
                .body("content[0].customerName", not(emptyOrNullString()))
                .body("content[0].lines[0].sku", not(emptyOrNullString()))
                .extract().path("content.id");

        assertThat(ids).map(String::valueOf).containsExactlyElementsOf(expectedIds);
    }

    @Test
    void sortsByTotalAscendingAcrossPages() {
        List<String> expectedIds = jdbc.queryForList(
                "select id::text from orders order by total asc, id asc offset 40 limit 5", String.class);

        List<Integer> ids = given().queryParam("sort", "total,asc").queryParam("page", 2).queryParam("size", 20)
                .when().get("/orders")
                .then().statusCode(200)
                .body("content", hasSize(5))
                .extract().path("content.id");

        assertThat(ids).map(String::valueOf).containsExactlyElementsOf(expectedIds);
    }

    @Test
    void rejectsUnknownSortProperty() {
        given().queryParam("sort", "customer.email").when().get("/orders")
                .then().statusCode(400)
                .contentType("application/problem+json")
                .body("type", equalTo("/problems/bad-request"));
    }

    @Test
    void returnsOrderDetails() {
        Map<String, Object> row = jdbc.queryForMap("""
                select o.id, c.name, count(l.id) as lines from orders o
                join customers c on c.id = o.customer_id join order_lines l on l.order_id = o.id
                where o.id = 7 group by o.id, c.name
                """);

        given().when().get("/orders/{id}", 7)
                .then().statusCode(200)
                .body("id", equalTo(7))
                .body("customerName", equalTo(row.get("name")))
                .body("lines", hasSize(((Number) row.get("lines")).intValue()));
    }

    @Test
    void unknownOrderIsNotFound() {
        given().when().get("/orders/{id}", 999_999)
                .then().statusCode(404)
                .contentType("application/problem+json");
    }

    @Test
    void placingAnOrderDecrementsStock() {
        int stockBefore = stock(3);

        given().contentType(ContentType.JSON)
                .body(Map.of("customerId", 1, "lines", List.of(Map.of("productId", 3, "quantity", 2))))
                .when().post("/orders")
                .then().statusCode(201)
                .header("Location", org.hamcrest.Matchers.startsWith("/orders/"))
                .body("customerId", equalTo(1))
                .body("lines[0].productId", equalTo(3))
                .body("lines[0].quantity", equalTo(2))
                .body("status", equalTo("PLACED"));

        assertThat(stock(3)).isEqualTo(stockBefore - 2);
    }

    @Test
    void rejectsOrderAboveAvailableStock() {
        jdbc.update("update products set stock = 1 where id = 4");

        given().contentType(ContentType.JSON)
                .body(Map.of("customerId", 1, "lines", List.of(Map.of("productId", 4, "quantity", 2))))
                .when().post("/orders")
                .then().statusCode(409)
                .body("type", equalTo("/problems/insufficient-stock"));

        assertThat(stock(4)).isEqualTo(1);
    }

    @Test
    void rejectsInvalidOrderRequest() {
        given().contentType(ContentType.JSON)
                .body(Map.of("customerId", 1, "lines", List.of()))
                .when().post("/orders")
                .then().statusCode(400)
                .contentType("application/problem+json");
    }

    private int stock(long productId) {
        return jdbc.queryForObject("select stock from products where id = ?", Integer.class, productId);
    }
}
