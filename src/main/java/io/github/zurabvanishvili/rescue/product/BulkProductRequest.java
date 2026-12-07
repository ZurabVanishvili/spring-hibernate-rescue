package io.github.zurabvanishvili.rescue.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record BulkProductRequest(@NotEmpty @Size(max = 100_000) List<@Valid NewProduct> products) {
}
