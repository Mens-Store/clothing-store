package com.example.mens_clothing_store.order.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderExpirationScheduler {

    private final OrderExpirationService expirationService;

    @Scheduled(fixedDelayString = "${app.payment.expiration-check-ms:60000}")
    public void expireUnpaidOrders() {
        LocalDateTime now = LocalDateTime.now();

        for (Long orderId : expirationService.findExpiredOrderIds(now)) {
            try {
                expirationService.expireOrder(orderId, now);
            } catch (RuntimeException ex) {
                log.error("Failed to expire order {}", orderId, ex);
            }
        }
    }
}
