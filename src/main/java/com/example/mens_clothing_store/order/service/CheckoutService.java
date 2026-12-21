package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.order.dto.CheckoutResponse;
import com.example.mens_clothing_store.order.dto.CreateOrderRequest;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Checkout facade. It has no surrounding transaction on purpose:
 * order creation + inventory reservation commit first, then the payment is
 * created and the provider is called outside any database transaction.
 */
@Service
@RequiredArgsConstructor
public class CheckoutService {

    private final OrderService orderService;
    private final PaymentService paymentService;
    private final PaymentFlowService paymentFlowService;

    public CheckoutResponse checkout(
            Long userId,
            CreateOrderRequest request,
            String idempotencyKey
    ) {
        OrderCreationResult creation;

        try {
            creation = orderService.createPendingOrder(
                    userId,
                    request,
                    idempotencyKey
            );
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyKey == null || idempotencyKey.isBlank()) {
                throw ex;
            }

            creation = orderService
                    .findExistingCheckout(userId, idempotencyKey)
                    .orElseThrow(() -> ex);
        }

        Long orderId = creation.orderId();
        PaymentResponse payment;

        if (creation.created()) {
            payment = paymentFlowService.initiatePayment(
                    orderId,
                    idempotencyKey
            );
        } else {
            Optional<PaymentResponse> latestPayment =
                    paymentService.findLatestPayment(orderId);

            payment = latestPayment.orElseGet(() ->
                    paymentFlowService.initiatePayment(
                            orderId,
                            idempotencyKey
                    )
            );
        }

        return new CheckoutResponse(
                orderService.getOwnedOrder(userId, orderId),
                payment
        );
    }
}
