package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.constraints.NotEmpty;

public record CategoryCreateRequest(
        @NotEmpty
        String name,
        @NotEmpty
        String slug,

        Long parentId
) {
}
