package io.github.zurabvanishvili.rescue.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderView(
        Long id,
        Long customerId,
        String customerName,
        OrderStatus status,
        BigDecimal total,
        Instant createdAt,
        List<OrderLineView> lines) {

    static OrderView from(Order order) {
        return new OrderView(order.getId(), order.getCustomer().getId(), order.getCustomer().getName(),
                order.getStatus(), order.getTotal(), order.getCreatedAt(),
                order.getLines().stream().map(OrderLineView::from).toList());
    }
}
