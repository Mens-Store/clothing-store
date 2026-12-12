package com.example.mens_clothing_store.cart.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(
        Long id,
        List<CartItemResponse> items,
        Integer totalQuantity,
        BigDecimal totalPrice
) {}