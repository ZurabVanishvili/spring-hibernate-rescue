package io.github.zurabvanishvili.rescue.product;

import java.math.BigDecimal;

public record ProductView(Long id, String sku, String name, BigDecimal price, int stock) {

    static ProductView from(Product product) {
        return new ProductView(product.getId(), product.getSku(), product.getName(), product.getPrice(),
                product.getStock());
    }
}
