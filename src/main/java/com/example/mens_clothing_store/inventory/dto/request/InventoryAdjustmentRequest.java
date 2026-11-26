package com.example.mens_clothing_store.inventory.dto.request;

import com.example.mens_clothing_store.inventory.model.InventoryAdjustmentDirection;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InventoryAdjustmentRequest(

        @NotNull
        @Positive
        Integer quantity,

        @NotNull
        InventoryAdjustmentDirection direction,

        @NotBlank
        @Size(max = 255)
        String reason
) {}