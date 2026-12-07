package io.github.zurabvanishvili.rescue.order;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    /** Loads the orders with customer, lines and line products in a single query. */
    @EntityGraph(attributePaths = {"customer", "lines", "lines.product"})
    @Query("select o from Order o where o.id in :ids")
    List<Order> findWithCustomerAndLinesByIdIn(Collection<Long> ids);
}
