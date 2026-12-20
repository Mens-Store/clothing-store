package com.example.mens_clothing_store.order.controller;

import com.example.mens_clothing_store.payment.dto.RefundRequest;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final RefundService refundService;

    @PostMapping("/{orderId}/refund")
    public ResponseEntity<RefundResponse> refund(
            @PathVariable Long orderId,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey,
            @Valid @RequestBody RefundRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(refundService.refundOrder(
                        orderId,
                        request.amount(),
                        idempotencyKey
                ));
    }
}
