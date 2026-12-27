package com.example.mens_clothing_store.payment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically retries refunds left in PENDING status (for example when the
 * local transaction failed after the provider refund succeeded). Each retry
 * reuses the refund idempotency key, so the provider cannot move money twice.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RefundReconciliationScheduler {

    private final PaymentService paymentService;
    private final RefundService refundService;

    @Scheduled(
            fixedDelayString = "${app.payment.refund-reconciliation-ms:60000}",
            initialDelayString = "${app.payment.refund-reconciliation-initial-delay-ms:60000}"
    )
    public void reconcilePendingRefunds() {
        for (Long refundId : paymentService.findPendingRefundIds()) {
            try {
                refundService.recoverPendingRefund(refundId);
            } catch (RuntimeException ex) {
                log.warn("Failed to reconcile pending refund {}", refundId, ex);
            }
        }
    }
}
