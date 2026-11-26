package com.example.mens_clothing_store.inventory.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class InventoryExpirationScheduler {

    private final InventoryReservationService reservationService;

    public InventoryExpirationScheduler(InventoryReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelay = 60_000)
    public void expireReservations() {
        reservationService.expireExpiredReservations();
    }
}
