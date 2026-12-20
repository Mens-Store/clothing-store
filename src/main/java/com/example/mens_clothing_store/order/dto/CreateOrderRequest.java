package com.example.mens_clothing_store.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CreateOrderRequest(

        @NotNull
        @Valid
        DeliveryDetailsRequest delivery

) {}
