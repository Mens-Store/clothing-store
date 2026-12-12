package com.example.mens_clothing_store.catalog.dto.response;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;

public record SizeCreateResponse(
        String name,
        Integer sortOrder
) {
}
