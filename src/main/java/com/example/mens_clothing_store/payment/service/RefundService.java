package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayRefund;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundRequest;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundStatus;
import com.example.mens_clothing_store.payment.gateway.PaymentGateway;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Idempotent refund orchestration. The refundable amount is reserved in the
 * database before the external gateway call; the gateway result is persisted
 * in a separate transaction. A DB rollback never cancels money already moved
 * by the provider; an unfinished PENDING refund is retried with the same
 * idempotency key (on repeated request or by reconciliation) so the provider
 * returns the already-completed refund without moving money twice.
 */
@Service
@RequiredArgsConstructor
public class RefundService {

    private final PaymentService paymentService;
    private final PaymentGateway paymentGateway;

    public RefundResponse refundOrder(
            Long orderId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        Long paymentId = paymentService.findRefundablePaymentId(orderId);
        return refundPayment(paymentId, amount, idempotencyKey);
    }

    public RefundResponse refundPayment(
            Long paymentId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        RefundBooking booking = paymentService.reserveRefund(
                paymentId,
                amount,
                idempotencyKey
        );

        if (booking.existing()) {
            RefundResponse existing = paymentService.getRefundResponse(
                    booking.refundId()
            );

            if (existing.status() != RefundStatus.PENDING) {
                return existing;
            }

            // The refund was reserved but not finalized (for example a local
            // commit failed after the provider already succeeded). Retry the
            // same idempotent provider call instead of returning a stale
            // PENDING response forever.
            return submitRefund(booking.refundId(), false);
        }

        return submitRefund(booking.refundId(), true);
    }

    /**
     * Reconciles a refund left in PENDING status by retrying the idempotent
     * provider call. A transient provider error keeps the refund PENDING so a
     * later reconciliation run can finish it.
     */
    public RefundResponse recoverPendingRefund(Long refundId) {
        RefundResponse refund = paymentService.getRefundResponse(refundId);

        if (refund.status() != RefundStatus.PENDING) {
            return refund;
        }

        return submitRefund(refundId, false);
    }

    private RefundResponse submitRefund(
            Long refundId,
            boolean failOnDecline
    ) {
        RefundGatewayData data = paymentService.getRefundGatewayData(refundId);

        GatewayRefund gatewayRefund;

        try {
            gatewayRefund = paymentGateway.refund(
                    new GatewayRefundRequest(
                            data.idempotencyKey(),
                            data.externalPaymentId(),
                            data.amount(),
                            data.currency()
                    )
            );
        } catch (RuntimeException ex) {
            if (failOnDecline) {
                paymentService.failRefund(refundId);
            }

            if (ex instanceof PaymentGatewayException gatewayException) {
                throw gatewayException;
            }

            throw new PaymentGatewayException(
                    "Refund request failed at the payment provider",
                    ex
            );
        }

        if (gatewayRefund == null
                || gatewayRefund.status() != GatewayRefundStatus.SUCCEEDED
                || gatewayRefund.externalRefundId() == null
                || gatewayRefund.externalRefundId().isBlank()) {
            // A definitive provider decline releases the reserved amount.
            // Unknown/transient failures above leave PENDING for a retry.
            paymentService.failRefund(refundId);

            throw new PaymentGatewayException(
                    "Payment provider rejected the refund"
            );
        }

        paymentService.completeRefund(
                refundId,
                gatewayRefund.externalRefundId()
        );

        return paymentService.getRefundResponse(refundId);
    }
}
