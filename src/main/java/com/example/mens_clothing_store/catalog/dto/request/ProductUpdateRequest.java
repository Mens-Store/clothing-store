package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductUpdateRequest(

        @NotBlank
        @Size(max = 150)
        String name,

        @Size(max = 5000)
        String description,

        @NotNull
        @Positive
        Long categoryId,

        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        BigDecimal basePrice,

        @NotNull
        Boolean active

) {}
