package com.example.mens_clothing_store.payment.service;

import java.math.BigDecimal;

public record RefundGatewayData(
        String idempotencyKey,
        String externalPaymentId,
        BigDecimal amount,
        String currency
) {
}
