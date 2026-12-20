package com.example.mens_clothing_store.order.controller;

import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.order.service.OrderService;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.payment.service.PaymentService;
import com.example.mens_clothing_store.user.model.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final PaymentService paymentService;
    private final PaymentFlowService paymentFlowService;

    @GetMapping
    public ResponseEntity<PagedModel<OrderResponse>> getOrders(
            @AuthenticationPrincipal UserPrincipal principal,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(
                orderService.getOwnedOrders(userId(principal), pageable)
        );
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(
                orderService.getOwnedOrder(userId(principal), orderId)
        );
    }

    @GetMapping("/{orderId}/payment")
    public ResponseEntity<PaymentResponse> getPayment(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(
                paymentService.getLatestPaymentForOrder(
                        userId(principal),
                        orderId
                )
        );
    }

    @PostMapping("/{orderId}/payments")
    public ResponseEntity<PaymentResponse> initiatePayment(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId,
            @RequestHeader(value = "Idempotency-Key", required = false)
            String idempotencyKey
    ) {
        Long userId = userId(principal);

        // Ownership check: another user's order is reported as not found.
        orderService.ensureOwned(userId, orderId);

        return ResponseEntity.ok(
                paymentFlowService.initiatePayment(orderId, idempotencyKey)
        );
    }

    private static Long userId(UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new AccessDeniedException("Authenticated user is required");
        }

        return principal.getUserId();
    }
}
