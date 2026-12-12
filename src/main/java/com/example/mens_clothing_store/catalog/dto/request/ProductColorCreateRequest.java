package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ProductColorCreateRequest(
        @NotNull Long colorId,

        @NotEmpty
        List<@Valid ProductVariantCreateRequest> variants,

        List<Integer> imageIndexes
) {
}
