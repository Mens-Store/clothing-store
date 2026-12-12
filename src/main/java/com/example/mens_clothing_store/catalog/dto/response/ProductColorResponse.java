package com.example.mens_clothing_store.catalog.dto.response;

import java.util.List;

public record ProductColorResponse(
        Long id,
        String name,
        String hexCode,
        List<ProductImageResponse> images,
        List<ProductSizeResponse> sizes
) {}
