package com.example.mens_clothing_store.order.dto;

import jakarta.validation.constraints.*;

public record CreateOrderRequest(

        @NotNull
        @Positive
        Long addressId,

        @NotBlank
        @Pattern(regexp = "^\\+?[0-9]{10,15}$")
        String phone

) {}
