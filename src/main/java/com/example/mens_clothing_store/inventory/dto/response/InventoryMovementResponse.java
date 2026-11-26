package com.example.mens_clothing_store.inventory.dto.response;

import com.example.mens_clothing_store.inventory.model.InventoryMovementType;

import java.time.LocalDateTime;

public record InventoryMovementResponse(
        Long id,
        Long variantId,
        String productName,
        String sku,
        InventoryMovementType movementType,
        Integer quantity,
        String reason,
        Long orderId,
        LocalDateTime createdAt
) {}