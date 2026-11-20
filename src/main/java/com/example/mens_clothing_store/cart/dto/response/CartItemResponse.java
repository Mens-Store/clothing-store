package com.example.mens_clothing_store.cart.dto.response;

import java.math.BigDecimal;

public record CartItemResponse(

        Long id,
        Long variantId,
        String productName,
        String sku,
        String color,
        String size,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal subtotal

) {}