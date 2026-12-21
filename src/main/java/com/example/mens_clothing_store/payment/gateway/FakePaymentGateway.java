package com.example.mens_clothing_store.payment.gateway;

import com.example.mens_clothing_store.common.exception.PaymentConflictException;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory payment provider mock for local development and tests.
 * Disabled in production profile. It never marks a payment as paid on its own:
 * the outcome is driven explicitly through the dev simulation endpoint.
 */
@Component
@Profile("!prod")
public class FakePaymentGateway implements PaymentGateway {

    private final Map<String, FakePaymentState> payments = new ConcurrentHashMap<>();
    private final Map<String, String> paymentIdByIdempotencyKey = new ConcurrentHashMap<>();
    private final Map<String, GatewayRefund> refundsByIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public PaymentProvider provider() {
        return PaymentProvider.FAKE;
    }

    @Override
    public synchronized GatewayPayment createPayment(GatewayPaymentRequest request) {
        validateCreateRequest(request);

        String existingId = paymentIdByIdempotencyKey.get(request.idempotencyKey());
        if (existingId != null) {
            return toGatewayPayment(payments.get(existingId));
        }

        String externalId = "fake-pay-" + UUID.randomUUID();
        FakePaymentState state = new FakePaymentState(
                externalId,
                request.amount(),
                request.currency().toUpperCase(java.util.Locale.ROOT)
        );

        payments.put(externalId, state);
        paymentIdByIdempotencyKey.put(request.idempotencyKey(), externalId);

        return toGatewayPayment(state);
    }

    @Override
    public synchronized GatewayPayment getPaymentStatus(String externalPaymentId) {
        return toGatewayPayment(requirePayment(externalPaymentId));
    }

    @Override
    public synchronized GatewayRefund refund(GatewayRefundRequest request) {
        if (request == null
                || request.idempotencyKey() == null
                || request.idempotencyKey().isBlank()) {
            throw new IllegalArgumentException("Refund idempotency key is required");
        }

        GatewayRefund existing = refundsByIdempotencyKey.get(request.idempotencyKey());
        if (existing != null) {
            return existing;
        }

        FakePaymentState state = requirePayment(request.externalPaymentId());

        if (state.status != GatewayPaymentStatus.SUCCEEDED) {
            throw new PaymentGatewayException("Payment is not captured");
        }

        if (request.amount() == null
                || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new PaymentGatewayException("Refund amount must be positive");
        }

        if (request.currency() == null
                || !state.currency.equalsIgnoreCase(request.currency())) {
            throw new PaymentGatewayException("Refund currency mismatch");
        }

        if (state.refundedAmount.add(request.amount()).compareTo(state.amount) > 0) {
            throw new PaymentGatewayException("Refund exceeds captured amount");
        }

        state.refundedAmount = state.refundedAmount.add(request.amount());

        GatewayRefund refund = new GatewayRefund(
                "fake-refund-" + UUID.randomUUID(),
                GatewayRefundStatus.SUCCEEDED
        );
        refundsByIdempotencyKey.put(request.idempotencyKey(), refund);
        return refund;
    }

    /**
     * Test-only hook that emulates the provider-side outcome of a payment.
     */
    public synchronized void simulateOutcome(
            String externalPaymentId,
            GatewayPaymentStatus outcome
    ) {
        FakePaymentState state = requirePayment(externalPaymentId);

        if (outcome != GatewayPaymentStatus.SUCCEEDED
                && outcome != GatewayPaymentStatus.FAILED) {
            throw new IllegalArgumentException(
                    "Fake payment outcome must be SUCCEEDED or FAILED"
            );
        }

        if (state.status != GatewayPaymentStatus.PENDING) {
            throw new PaymentConflictException("Fake payment is already final");
        }

        state.status = outcome;
    }

    private FakePaymentState requirePayment(String externalPaymentId) {
        if (externalPaymentId == null || externalPaymentId.isBlank()) {
            throw new PaymentNotFoundException("Payment not found");
        }

        FakePaymentState state = payments.get(externalPaymentId);

        if (state == null) {
            throw new PaymentNotFoundException("Payment not found");
        }

        return state;
    }

    private GatewayPayment toGatewayPayment(FakePaymentState state) {
        if (state == null) {
            throw new PaymentGatewayException("Fake payment state is missing");
        }

        String paymentUrl = state.status == GatewayPaymentStatus.PENDING
                ? "/api/dev/payments/" + state.externalPaymentId + "/simulate"
                : null;

        return new GatewayPayment(
                state.externalPaymentId,
                paymentUrl,
                state.status,
                state.amount,
                state.currency
        );
    }

    private void validateCreateRequest(GatewayPaymentRequest request) {
        if (request == null) {
            throw new PaymentGatewayException("Payment request is required");
        }

        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()) {
            throw new PaymentGatewayException("Idempotency key is required");
        }

        if (request.amount() == null
                || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new PaymentGatewayException("Payment amount must be positive");
        }

        if (request.currency() == null || request.currency().isBlank()) {
            throw new PaymentGatewayException("Payment currency is required");
        }
    }

    private static final class FakePaymentState {

        private final String externalPaymentId;
        private final BigDecimal amount;
        private final String currency;
        private GatewayPaymentStatus status = GatewayPaymentStatus.PENDING;
        private BigDecimal refundedAmount = BigDecimal.ZERO;

        private FakePaymentState(
                String externalPaymentId,
                BigDecimal amount,
                String currency
        ) {
            this.externalPaymentId = externalPaymentId;
            this.amount = amount;
            this.currency = currency;
        }
    }
}
