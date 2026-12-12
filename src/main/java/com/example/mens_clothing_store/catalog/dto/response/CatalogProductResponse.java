package com.example.mens_clothing_store.catalog.dto.response;

import java.math.BigDecimal;

public record CatalogProductResponse(
        Long id,
        String name,
        String categoryName,
        BigDecimal priceFrom,
        String primaryImage
) {
}