package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ProductImageCreateRequest(

        @NotNull
        Long mediaAssetId,

        @NotNull
        @PositiveOrZero
        Integer sortOrder,

        boolean primary
) {}

