package com.example.mens_clothing_store.catalog.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductVariantCreateRequest(

        @NotBlank
        @Size(max = 50)
        String sku,

        @NotNull
        @Positive
        Long colorId,

        @NotNull
        @Positive
        Long sizeId,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 10, fraction = 2)
        BigDecimal price

) {}
