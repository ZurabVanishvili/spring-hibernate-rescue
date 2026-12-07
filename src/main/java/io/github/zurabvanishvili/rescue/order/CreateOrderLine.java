package io.github.zurabvanishvili.rescue.order;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateOrderLine(@NotNull Long productId, @Positive @Max(1_000) int quantity) {
}
