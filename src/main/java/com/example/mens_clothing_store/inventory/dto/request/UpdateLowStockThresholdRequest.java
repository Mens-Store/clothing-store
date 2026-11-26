package com.example.mens_clothing_store.inventory.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record UpdateLowStockThresholdRequest(

        @NotNull
        @PositiveOrZero
        Integer threshold
) {}