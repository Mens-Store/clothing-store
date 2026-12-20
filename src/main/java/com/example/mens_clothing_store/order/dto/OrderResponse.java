package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.order.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(

        Long id,
        String orderNumber,
        OrderStatus status,
        List<OrderItemResponse> items,
        BigDecimal itemsTotal,
        BigDecimal deliveryCost,
        BigDecimal discount,
        BigDecimal totalAmount,
        String customerName,
        String customerPhone,
        String deliveryAddress,
        DeliveryResponse delivery,
        LocalDateTime paymentExpiresAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt

) {}
