package com.example.mens_clothing_store.catalog.dto.response;

import java.math.BigDecimal;

public record ProductVariantResponse(
        Long id,
        String sku,
        String sizeName,
        BigDecimal price,
        Integer availableQuantity,
        boolean active
) {}
