package com.example.mens_clothing_store.payment.gateway;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fail-closed placeholder for production until a real payment provider
 * integration is configured. It allows the application context to start in
 * the prod profile while every payment operation fails explicitly instead of
 * silently using the in-memory fake gateway.
 */
@Component
@Profile("prod")
@RequiredArgsConstructor
public class UnconfiguredPaymentGateway implements PaymentGateway {

    private final PaymentProperties paymentProperties;

    @Override
    public PaymentProvider provider() {
        return paymentProperties.provider();
    }

    @Override
    public GatewayPayment createPayment(GatewayPaymentRequest request) {
        throw notConfigured();
    }

    @Override
    public GatewayPayment getPaymentStatus(String externalPaymentId) {
        throw notConfigured();
    }

    @Override
    public GatewayRefund refund(GatewayRefundRequest request) {
        throw notConfigured();
    }

    private PaymentGatewayException notConfigured() {
        return new PaymentGatewayException(
                "Payment provider integration is not configured for production"
        );
    }
}
