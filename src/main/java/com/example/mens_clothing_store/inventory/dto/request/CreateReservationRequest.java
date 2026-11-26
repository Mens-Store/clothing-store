package com.example.mens_clothing_store.inventory.dto.request;

import jakarta.validation.constraints.*;

import java.time.LocalDateTime;

public record CreateReservationRequest(

        @NotNull
        Long variantId,

        @NotNull
        Long orderId,

        @NotNull
        @Positive
        Integer quantity,

        @NotNull
        @Future
        LocalDateTime expiresAt
) {}