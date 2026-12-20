package com.example.mens_clothing_store.order.dto;

import java.math.BigDecimal;

public record OrderItemResponse(

        Long id,
        Long variantId,
        String productName,
        String sku,
        String colorName,
        String sizeName,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal subtotal

) {}
