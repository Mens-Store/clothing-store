package com.example.mens_clothing_store.payment.gateway;

import java.math.BigDecimal;

public record GatewayPayment(
        String externalPaymentId,
        String paymentUrl,
        GatewayPaymentStatus status,
        BigDecimal amount,
        String currency
) {}
