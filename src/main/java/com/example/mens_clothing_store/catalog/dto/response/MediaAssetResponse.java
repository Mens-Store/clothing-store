package com.example.mens_clothing_store.catalog.dto.response;

public record MediaAssetResponse(
        Long id,
        String status,
        ImageUrlsResponse images
) {}
