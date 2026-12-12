package com.example.mens_clothing_store.catalog.dto.response;

import java.math.BigDecimal;

public record ProductSizeResponse(
        Long variantId,
        Long sizeId,
        String name,
        Integer sortOrder,
        BigDecimal price,
        Integer availableQuantity,
        boolean available
) {
}