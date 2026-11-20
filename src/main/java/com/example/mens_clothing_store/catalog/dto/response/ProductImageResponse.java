package com.example.mens_clothing_store.catalog.dto.response;

public record ProductImageResponse(
        Long id,
        String url,
        Integer sortOrder,
        boolean primary
) {}
