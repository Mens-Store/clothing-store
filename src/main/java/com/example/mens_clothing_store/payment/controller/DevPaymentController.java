package com.example.mens_clothing_store.payment.controller;

import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.dto.SimulatePaymentRequest;
import com.example.mens_clothing_store.payment.gateway.FakePaymentGateway;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentStatus;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint that emulates a provider webhook for FakePaymentGateway.
 * Not registered in the production profile.
 */
@RestController
@RequestMapping("/api/dev/payments")
@Profile("!prod")
@RequiredArgsConstructor
public class DevPaymentController {

    private final FakePaymentGateway fakePaymentGateway;
    private final PaymentFlowService paymentFlowService;

    @PostMapping("/{externalPaymentId}/simulate")
    public ResponseEntity<PaymentResponse> simulate(
            @PathVariable String externalPaymentId,
            @Valid @RequestBody SimulatePaymentRequest request
    ) {
        GatewayPaymentStatus status = switch (request.outcome()) {
            case SUCCESS -> GatewayPaymentStatus.SUCCEEDED;
            case FAILURE -> GatewayPaymentStatus.FAILED;
        };

        fakePaymentGateway.simulateOutcome(externalPaymentId, status);

        return ResponseEntity.ok(
                paymentFlowService.handleProviderStatusUpdate(
                        externalPaymentId
                )
        );
    }
}
