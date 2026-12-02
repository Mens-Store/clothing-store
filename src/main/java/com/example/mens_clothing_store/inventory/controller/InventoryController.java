package com.example.mens_clothing_store.inventory.controller;

import com.example.mens_clothing_store.inventory.dto.request.InventoryAdjustmentRequest;
import com.example.mens_clothing_store.inventory.dto.request.InventoryOperationRequest;
import com.example.mens_clothing_store.inventory.dto.request.UpdateLowStockThresholdRequest;
import com.example.mens_clothing_store.inventory.dto.response.InventoryBalanceResponse;
import com.example.mens_clothing_store.inventory.service.InventoryBalanceService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/inventory")
public class InventoryController {

    private final InventoryBalanceService inventoryBalanceService;

    public InventoryController(InventoryBalanceService inventoryBalanceService) {
        this.inventoryBalanceService = inventoryBalanceService;
    }

    @GetMapping("/balances")
    public ResponseEntity<PagedModel<InventoryBalanceResponse>> getAllBalances(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long sizeId,
            @RequestParam(required = false) String sku,
            @PageableDefault(size = 20) Pageable pageable
            ) {
        return ResponseEntity.ok(
                inventoryBalanceService.getAllBalances(
                        categoryId,
                        sizeId,
                        sku,
                        pageable
                )
        );
    }

    @GetMapping("/balances/{variantId}")
    public ResponseEntity<InventoryBalanceResponse> getBalance(
            @PathVariable Long variantId
    ) {
        return ResponseEntity.ok(
                inventoryBalanceService.getBalance(variantId)
        );
    }

    @PostMapping("/balances/{variantId}/receipt")
    public ResponseEntity<InventoryBalanceResponse> receive(
            @PathVariable Long variantId,
            @Valid @RequestBody InventoryOperationRequest request
    ) {
        return ResponseEntity.ok(
                inventoryBalanceService.receive(variantId, request)
        );
    }

    @PostMapping("/balances/{variantId}/write-off")
    public ResponseEntity<InventoryBalanceResponse> writeOff(
            @PathVariable Long variantId,
            @Valid @RequestBody InventoryOperationRequest request
    ) {
        return ResponseEntity.ok(
                inventoryBalanceService.writeOff(variantId, request)
        );
    }

    @PostMapping("/balances/{variantId}/adjustment")
    public ResponseEntity<InventoryBalanceResponse> adjust(
            @PathVariable Long variantId,
            @Valid @RequestBody InventoryAdjustmentRequest request
    ) {
        return ResponseEntity.ok(
                inventoryBalanceService.adjust(variantId, request)
        );
    }

    @PatchMapping("/balances/{variantId}/threshold")
    public ResponseEntity<InventoryBalanceResponse> updateThreshold(
            @PathVariable Long variantId,
            @Valid @RequestBody UpdateLowStockThresholdRequest request
    ) {
        return ResponseEntity.ok(
                inventoryBalanceService.updateLowStockThreshold(
                        variantId,
                        request
                )
        );
    }
}