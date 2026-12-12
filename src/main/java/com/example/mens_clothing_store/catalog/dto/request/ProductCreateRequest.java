package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record ProductCreateRequest(
        @NotBlank String name,
        String description,
        @NotNull Long categoryId,
        @NotNull @Positive BigDecimal basePrice,

        @NotEmpty
        List<@Valid ProductColorCreateRequest> colors,

        List<Integer> commonImageIndexes
) {
}
