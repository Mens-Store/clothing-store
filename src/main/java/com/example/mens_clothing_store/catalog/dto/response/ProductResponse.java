package com.example.mens_clothing_store.catalog.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record ProductResponse(

        Long id,
        String name,
        String description,
        String categoryName,
        BigDecimal basePrice,
        boolean active,
        List<ProductVariantResponse> variants,
        List<ProductImageResponse> images

) {}
