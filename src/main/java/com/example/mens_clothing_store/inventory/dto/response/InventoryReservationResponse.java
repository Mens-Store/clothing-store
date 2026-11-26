package com.example.mens_clothing_store.inventory.dto.response;

import com.example.mens_clothing_store.inventory.model.ReservationStatus;

import java.time.LocalDateTime;

public record InventoryReservationResponse(
        Long id,
        Long variantId,
        String productName,
        String sku,
        Long orderId,
        Integer quantity,
        ReservationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime createdAt
) {}
