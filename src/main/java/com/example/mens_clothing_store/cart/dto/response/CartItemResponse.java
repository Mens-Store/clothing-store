package com.example.mens_clothing_store.cart.dto.response;

import java.math.BigDecimal;

public record CartItemResponse(
        Long id,
        Long variantId,
        String productName,
        String colorName,
        String sizeName,
        String imageUrl,
        BigDecimal price,
        Integer quantity,
        BigDecimal totalPrice,
        Integer availableQuantity,
        boolean available
) {}