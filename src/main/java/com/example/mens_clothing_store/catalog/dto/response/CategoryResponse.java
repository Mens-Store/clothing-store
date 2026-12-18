package com.example.mens_clothing_store.catalog.dto.response;

public record CategoryResponse(
        Long id,
        String name,
        String slug,
        Long parentId,
        boolean active
) {
}
