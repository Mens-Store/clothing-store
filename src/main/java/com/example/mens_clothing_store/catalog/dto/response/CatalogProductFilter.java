package com.example.mens_clothing_store.catalog.dto.response;

import java.math.BigDecimal;

public record CatalogProductFilter(
        Long categoryId,
        BigDecimal minPrice,
        BigDecimal maxPrice
) {
}