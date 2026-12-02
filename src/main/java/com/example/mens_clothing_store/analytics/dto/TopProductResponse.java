package com.example.mens_clothing_store.analytics.dto;

import java.math.BigDecimal;

public record TopProductResponse(
        Long productId,
        String productName,
        String imageUrl,
        Long soldQuantity,
        BigDecimal revenue,
        BigDecimal profit,
        BigDecimal percentage
) {
}