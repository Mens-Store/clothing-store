package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record ProductVariantUpdateRequest(
        @NotBlank String sku,
        @NotNull @Positive BigDecimal price
) {
}
