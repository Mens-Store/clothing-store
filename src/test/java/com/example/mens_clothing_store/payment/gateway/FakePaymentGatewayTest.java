package com.example.mens_clothing_store.payment.gateway;

import com.example.mens_clothing_store.common.exception.PaymentConflictException;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FakePaymentGatewayTest {

    private final FakePaymentGateway gateway = new FakePaymentGateway();

    @Test
    void providerIsFake() {
        assertThat(gateway.provider()).isEqualTo(PaymentProvider.FAKE);
    }

    @Test
    void createPaymentReturnsPendingAndDoesNotConfirmImmediately() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));

        assertThat(payment.externalPaymentId()).startsWith("fake-pay-");
        assertThat(payment.status()).isEqualTo(GatewayPaymentStatus.PENDING);
        assertThat(payment.paymentUrl())
                .isEqualTo("/api/dev/payments/"
                        + payment.externalPaymentId()
                        + "/simulate");
        assertThat(payment.amount()).isEqualByComparingTo("2000.00");
        assertThat(payment.currency()).isEqualTo("RUB");

        GatewayPayment status = gateway.getPaymentStatus(
                payment.externalPaymentId()
        );
        assertThat(status.status()).isEqualTo(GatewayPaymentStatus.PENDING);
    }

    @Test
    void createPaymentIsIdempotentByIdempotencyKey() {
        GatewayPayment first = gateway.createPayment(request("key-1"));
        GatewayPayment second = gateway.createPayment(request("key-1"));

        assertThat(second.externalPaymentId())
                .isEqualTo(first.externalPaymentId());
    }

    @Test
    void simulateSuccessAllowsRefund() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.SUCCEEDED
        );

        assertThat(gateway.getPaymentStatus(payment.externalPaymentId()).status())
                .isEqualTo(GatewayPaymentStatus.SUCCEEDED);

        GatewayRefund refund = gateway.refund(new GatewayRefundRequest(
                "ref-1",
                payment.externalPaymentId(),
                new BigDecimal("500.00"),
                "RUB"
        ));

        assertThat(refund.status()).isEqualTo(GatewayRefundStatus.SUCCEEDED);
        assertThat(refund.externalRefundId()).startsWith("fake-refund-");
    }

    @Test
    void refundIsIdempotentByIdempotencyKey() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.SUCCEEDED
        );

        GatewayRefund first = gateway.refund(new GatewayRefundRequest(
                "ref-1",
                payment.externalPaymentId(),
                new BigDecimal("500.00"),
                "RUB"
        ));
        GatewayRefund second = gateway.refund(new GatewayRefundRequest(
                "ref-1",
                payment.externalPaymentId(),
                new BigDecimal("500.00"),
                "RUB"
        ));

        assertThat(second.externalRefundId())
                .isEqualTo(first.externalRefundId());
    }

    @Test
    void refundRejectsOverRefund() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.SUCCEEDED
        );

        gateway.refund(new GatewayRefundRequest(
                "ref-1",
                payment.externalPaymentId(),
                new BigDecimal("1500.00"),
                "RUB"
        ));

        assertThatThrownBy(() -> gateway.refund(new GatewayRefundRequest(
                "ref-2",
                payment.externalPaymentId(),
                new BigDecimal("600.00"),
                "RUB"
        )))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Refund exceeds captured amount");
    }

    @Test
    void refundRejectsFailedPayment() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.FAILED
        );

        assertThatThrownBy(() -> gateway.refund(new GatewayRefundRequest(
                "ref-1",
                payment.externalPaymentId(),
                new BigDecimal("500.00"),
                "RUB"
        )))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Payment is not captured");
    }

    @Test
    void simulateFailureMarksPaymentFailed() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.FAILED
        );

        assertThat(gateway.getPaymentStatus(payment.externalPaymentId()).status())
                .isEqualTo(GatewayPaymentStatus.FAILED);
    }

    @Test
    void simulateIsNotAllowedTwice() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));
        gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.SUCCEEDED
        );

        assertThatThrownBy(() -> gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.FAILED
        )).isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void simulateRejectsUnsupportedOutcome() {
        GatewayPayment payment = gateway.createPayment(request("key-1"));

        assertThatThrownBy(() -> gateway.simulateOutcome(
                payment.externalPaymentId(),
                GatewayPaymentStatus.PENDING
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unknownExternalIdIsReportedAsNotFound() {
        assertThatThrownBy(() -> gateway.getPaymentStatus("missing"))
                .isInstanceOf(PaymentNotFoundException.class);

        assertThatThrownBy(() -> gateway.simulateOutcome(
                "missing",
                GatewayPaymentStatus.SUCCEEDED
        )).isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void createRejectsInvalidRequest() {
        assertThatThrownBy(() -> gateway.createPayment(
                new GatewayPaymentRequest(
                        " ",
                        1L,
                        "ORD-1",
                        new BigDecimal("2000.00"),
                        "RUB",
                        "desc"
                )
        )).isInstanceOf(PaymentGatewayException.class);

        assertThatThrownBy(() -> gateway.createPayment(
                new GatewayPaymentRequest(
                        "key-1",
                        1L,
                        "ORD-1",
                        BigDecimal.ZERO,
                        "RUB",
                        "desc"
                )
        )).isInstanceOf(PaymentGatewayException.class);
    }

    private GatewayPaymentRequest request(String idempotencyKey) {
        return new GatewayPaymentRequest(
                idempotencyKey,
                10L,
                "ORD-1",
                new BigDecimal("2000.00"),
                "RUB",
                "Order ORD-1"
        );
    }
}
