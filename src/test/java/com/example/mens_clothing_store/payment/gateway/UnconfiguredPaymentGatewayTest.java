package com.example.mens_clothing_store.payment.gateway;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnconfiguredPaymentGatewayTest {

    private final UnconfiguredPaymentGateway gateway = new UnconfiguredPaymentGateway(
            new PaymentProperties(
                    PaymentProvider.TBANK,
                    "RUB",
                    Duration.ofMinutes(30),
                    60_000L
            )
    );

    @Test
    void providerComesFromConfiguration() {
        assertThat(gateway.provider()).isEqualTo(PaymentProvider.TBANK);
    }

    @Test
    void everyPaymentOperationFailsClosed() {
        GatewayPaymentRequest paymentRequest = new GatewayPaymentRequest(
                "payment-key",
                1L,
                "ORD-1",
                new BigDecimal("100.00"),
                "RUB",
                "Order ORD-1"
        );
        GatewayRefundRequest refundRequest = new GatewayRefundRequest(
                "refund-key",
                "external-payment-id",
                new BigDecimal("50.00"),
                "RUB"
        );

        assertThatThrownBy(() -> gateway.createPayment(paymentRequest))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("not configured");
        assertThatThrownBy(() -> gateway.getPaymentStatus("external-payment-id"))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("not configured");
        assertThatThrownBy(() -> gateway.refund(refundRequest))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("not configured");
    }
}
