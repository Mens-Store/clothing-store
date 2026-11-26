package com.example.mens_clothing_store.inventory.controller;

import com.example.mens_clothing_store.inventory.dto.request.CreateReservationRequest;
import com.example.mens_clothing_store.inventory.dto.response.InventoryReservationResponse;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/inventory/reservations")
public class InventoryReservationController {

    private final InventoryReservationService reservationService;

    public InventoryReservationController(InventoryReservationService reservationService) {
        this.reservationService = reservationService;

    }

    @PostMapping
    public ResponseEntity<InventoryReservationResponse> createReservation(
            @Valid @RequestBody CreateReservationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservationService.createReservation(request));
    }

    @GetMapping
    public ResponseEntity<List<InventoryReservationResponse>> getReservations(
            @RequestParam(defaultValue = "ACTIVE") ReservationStatus status
    ) {
        List<InventoryReservationResponse> reservations =
                reservationService.getReservations(status);

        return ResponseEntity.ok(reservations);
    }

    @PatchMapping("/{reservationId}/release")
    public ResponseEntity<Void> releaseReservation(
            @PathVariable Long reservationId
    ) {
        reservationService.releaseReservation(reservationId);

        return ResponseEntity.noContent().build();
    }
}