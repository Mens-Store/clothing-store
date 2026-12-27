package com.example.mens_clothing_store.payment.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundReconciliationSchedulerTest {

    @Mock
    private PaymentService paymentService;

    @Mock
    private RefundService refundService;

    @Test
    void reconcilesEveryPendingRefundAndContinuesAfterFailure() {
        when(paymentService.findPendingRefundIds()).thenReturn(List.of(1L, 2L));
        doThrow(new RuntimeException("provider timeout"))
                .when(refundService).recoverPendingRefund(1L);

        RefundReconciliationScheduler scheduler =
                new RefundReconciliationScheduler(paymentService, refundService);

        scheduler.reconcilePendingRefunds();

        verify(refundService).recoverPendingRefund(1L);
        verify(refundService).recoverPendingRefund(2L);
    }
}
