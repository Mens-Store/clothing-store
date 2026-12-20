package com.example.mens_clothing_store.order.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderExpirationSchedulerTest {

    @Mock
    private OrderExpirationService expirationService;

    @Test
    void expiresEveryExpiredOrderAndContinuesAfterFailure() {
        OrderExpirationScheduler scheduler =
                new OrderExpirationScheduler(expirationService);

        when(expirationService.findExpiredOrderIds(any(LocalDateTime.class)))
                .thenReturn(List.of(1L, 2L, 3L));
        when(expirationService.expireOrder(eq(1L), any(LocalDateTime.class)))
                .thenReturn(true);
        when(expirationService.expireOrder(eq(2L), any(LocalDateTime.class)))
                .thenThrow(new RuntimeException("lock timeout"));
        when(expirationService.expireOrder(eq(3L), any(LocalDateTime.class)))
                .thenReturn(true);

        scheduler.expireUnpaidOrders();

        verify(expirationService).expireOrder(eq(1L), any(LocalDateTime.class));
        verify(expirationService).expireOrder(eq(2L), any(LocalDateTime.class));
        verify(expirationService).expireOrder(eq(3L), any(LocalDateTime.class));
    }
}
