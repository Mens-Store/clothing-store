package com.example.mens_clothing_store.analytics.dto;

import java.math.BigDecimal;
import java.util.List;

public record TopProductsPageResponse(
        List<TopProductResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        BigDecimal totalValue
) {
}