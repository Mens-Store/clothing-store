package com.example.mens_clothing_store.cart.dto.request;

import jakarta.validation.constraints.*;

public record UpdateCartItemRequest(

        @NotNull
        @Min(1)
        @Max(20)
        Integer quantity

) {}