package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayPayment;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentRequest;
import com.example.mens_clothing_store.payment.gateway.PaymentGateway;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Orchestrates payment flows around transaction boundaries:
 * DB state is committed first, the external gateway is called outside of a
 * database transaction, and its result is stored in a new transaction.
 */
@Service
@RequiredArgsConstructor
public class PaymentFlowService {

    private final PaymentService paymentService;
    private final RefundService refundService;
    private final PaymentGateway paymentGateway;

    public PaymentResponse initiatePayment(
            Long orderId,
            String idempotencyKey
    ) {
        PaymentAttempt attempt = paymentService.createOrGetPendingPayment(
                orderId,
                idempotencyKey
        );

        if (attempt.externalPaymentId() != null
                || attempt.status() != PaymentStatus.PENDING) {
            return paymentService.getPaymentResponse(attempt.paymentId());
        }

        if (paymentGateway.provider() != attempt.provider()) {
            paymentService.failGatewayCreation(attempt.paymentId());

            throw new PaymentGatewayException(
                    "Configured payment provider "
                            + attempt.provider()
                            + " is not supported by the active gateway"
            );
        }

        GatewayPayment gatewayPayment;

        try {
            gatewayPayment = paymentGateway.createPayment(
                    new GatewayPaymentRequest(
                            attempt.idempotencyKey(),
                            attempt.orderId(),
                            attempt.orderNumber(),
                            attempt.amount(),
                            attempt.currency(),
                            "Payment for order " + attempt.orderNumber()
                    )
            );
        } catch (RuntimeException ex) {
            paymentService.failGatewayCreation(attempt.paymentId());

            if (ex instanceof PaymentGatewayException gatewayException) {
                throw gatewayException;
            }

            throw new PaymentGatewayException(
                    "Failed to create a payment at the payment provider",
                    ex
            );
        }

        if (gatewayPayment == null
                || gatewayPayment.externalPaymentId() == null
                || gatewayPayment.externalPaymentId().isBlank()) {
            paymentService.failGatewayCreation(attempt.paymentId());

            throw new PaymentGatewayException(
                    "Payment provider returned no external payment identifier"
            );
        }

        paymentService.attachGatewayDetails(
                attempt.paymentId(),
                gatewayPayment.externalPaymentId(),
                gatewayPayment.paymentUrl()
        );

        return paymentService.getPaymentResponse(attempt.paymentId());
    }

    /**
     * Processes a verified provider status update (webhook in production,
     * fake gateway simulation in dev/test).
     */
    public PaymentResponse handleProviderStatusUpdate(String externalPaymentId) {
        GatewayPayment gatewayPayment = paymentGateway.getPaymentStatus(
                externalPaymentId
        );

        if (gatewayPayment == null) {
            throw new PaymentGatewayException(
                    "Payment provider returned an empty status"
            );
        }

        ConfirmationOutcome outcome = paymentService.applyProviderResult(
                externalPaymentId,
                gatewayPayment
        );

        if (outcome == ConfirmationOutcome.REFUND_REQUIRED) {
            PaymentResponse payment = paymentService.getPaymentByExternalId(
                    externalPaymentId
            );

            refundService.refundPayment(
                    payment.id(),
                    payment.amount(),
                    "late-refund-" + externalPaymentId
            );
        }

        return paymentService.getPaymentByExternalId(externalPaymentId);
    }
}
