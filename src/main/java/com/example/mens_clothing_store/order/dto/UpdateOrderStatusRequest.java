package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.order.model.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(

        @NotNull
        OrderStatus status

) {}
