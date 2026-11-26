package com.example.mens_clothing_store.inventory.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InventoryOperationRequest(

        @NotNull
        @Positive
        Integer quantity,

        @NotBlank
        @Size(max = 255)
        String reason
) {}