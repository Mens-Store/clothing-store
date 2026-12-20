package com.example.mens_clothing_store.payment.gateway;

public record GatewayRefund(
        String externalRefundId,
        GatewayRefundStatus status
) {}
