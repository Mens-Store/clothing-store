package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayRefund;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundRequest;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundStatus;
import com.example.mens_clothing_store.payment.gateway.PaymentGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Idempotent refund orchestration. The refundable amount is reserved in the
 * database before the external gateway call; the gateway result is persisted
 * in a separate transaction. A DB rollback never cancels money already moved
 * by the provider; failures are reverted explicitly.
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
            return paymentService.getRefundResponse(booking.refundId());
        }

        RefundGatewayData data = paymentService.getRefundGatewayData(
                booking.refundId()
        );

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
            paymentService.failRefund(booking.refundId());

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
            paymentService.failRefund(booking.refundId());

            throw new PaymentGatewayException(
                    "Payment provider rejected the refund"
            );
        }

        paymentService.completeRefund(
                booking.refundId(),
                gatewayRefund.externalRefundId()
        );

        return paymentService.getRefundResponse(booking.refundId());
    }
}
