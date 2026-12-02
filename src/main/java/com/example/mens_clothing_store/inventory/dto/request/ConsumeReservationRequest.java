package com.example.mens_clothing_store.inventory.dto.request;

import java.math.BigDecimal;

public record ConsumeReservationRequest(
        BigDecimal salePrice
) {
}