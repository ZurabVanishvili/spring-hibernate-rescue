package io.github.zurabvanishvili.rescue.order;

import java.math.BigDecimal;

public record OrderLineView(Long productId, String sku, String productName, int quantity, BigDecimal unitPrice) {

    static OrderLineView from(OrderLine line) {
        return new OrderLineView(line.getProduct().getId(), line.getProduct().getSku(), line.getProduct().getName(),
                line.getQuantity(), line.getUnitPrice());
    }
}
