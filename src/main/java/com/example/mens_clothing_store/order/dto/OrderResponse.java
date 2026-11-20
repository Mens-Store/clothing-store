package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.order.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(

        Long id,
        OrderStatus status,
        List<OrderItemResponse> items,
        BigDecimal totalAmount,
        BigDecimal deliveryCost,
        String customerName,
        String customerPhone,
        String deliveryAddress,
        LocalDateTime createdAt

) {}
