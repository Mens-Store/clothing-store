package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.persistence.Column;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;

public record SizeCreateRequest(
        @NotEmpty
        String name,
        @Positive
        Integer sortOrder
) {
}
