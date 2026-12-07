package io.github.zurabvanishvili.rescue.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    /** One page of order ids, sorted and paged by PostgreSQL, plus a count query for the total. */
    @Query(value = "select o.id from Order o", countQuery = "select count(o) from Order o")
    Page<Long> findPageOfIds(Pageable pageable);

    /** Loads the orders with customer, lines and line products in a single query. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    @Query("select o from Order o where o.id in :ids")
    List<Order> findWithCustomerAndLinesByIdIn(Collection<Long> ids);

    /** Loads one order with customer, lines and line products in a single query. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findWithCustomerAndLinesById(long id);
}
