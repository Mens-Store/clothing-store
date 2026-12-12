package com.example.mens_clothing_store.catalog.dto.response;

import java.util.List;

public record ProductDetailsResponse(
        Long id,
        String name,
        String description,
        String categoryName,
        Long defaultVariantId,
        Long defaultColorId,
        Long defaultSizeId,
        List<ProductImageResponse> commonImages,
        List<ProductColorResponse> colors
) {
}