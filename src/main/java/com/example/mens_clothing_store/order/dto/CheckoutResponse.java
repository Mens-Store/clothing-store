package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.payment.dto.PaymentResponse;

public record CheckoutResponse(

        OrderResponse order,
        PaymentResponse payment

) {}
