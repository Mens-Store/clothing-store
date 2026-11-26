package com.example.mens_clothing_store.inventory.controller;

import com.example.mens_clothing_store.inventory.dto.response.InventoryMovementResponse;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import com.example.mens_clothing_store.inventory.service.InventoryMovementService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/admin/inventory/movements")
public class InventoryMovementController {

    private final InventoryMovementService movementService;

    public InventoryMovementController(InventoryMovementService movementService) {
        this.movementService = movementService;
    }

    @GetMapping
    public ResponseEntity<List<InventoryMovementResponse>> getMovements(
            @RequestParam(required = false) Long variantId,
            @RequestParam(required = false) InventoryMovementType type,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to,
            @RequestParam(required = false) String sku
    ) {
        return ResponseEntity.ok(
                movementService.getMovements(
                        variantId,
                        type,
                        from,
                        to,
                        sku
                )
        );
    }
}