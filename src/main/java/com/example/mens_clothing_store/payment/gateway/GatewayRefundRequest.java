package com.example.mens_clothing_store.payment.gateway;

import java.math.BigDecimal;

public record GatewayRefundRequest(
        String idempotencyKey,
        String externalPaymentId,
        BigDecimal amount,
        String currency
) {}
