package com.example.mens_clothing_store.payment.gateway;

import java.math.BigDecimal;

/**
 * Internal gateway request DTO. Never expose provider SDK types to the domain.
 */
public record GatewayPaymentRequest(
        String idempotencyKey,
        Long orderId,
        String orderNumber,
        BigDecimal amount,
        String currency,
        String description
) {}
