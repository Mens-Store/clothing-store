package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;

import java.math.BigDecimal;

public record PaymentAttempt(
        Long paymentId,
        Long orderId,
        String orderNumber,
        PaymentProvider provider,
        BigDecimal amount,
        String currency,
        String idempotencyKey,
        PaymentStatus status,
        String externalPaymentId,
        String paymentUrl
) {
}
