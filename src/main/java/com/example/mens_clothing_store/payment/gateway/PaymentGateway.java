package com.example.mens_clothing_store.payment.gateway;

import com.example.mens_clothing_store.payment.model.PaymentProvider;

/**
 * Anti-corruption layer between the payment domain and an external provider.
 * All methods accept and return internal DTOs, never provider SDK types.
 */
public interface PaymentGateway {

    PaymentProvider provider();

    GatewayPayment createPayment(GatewayPaymentRequest request);

    GatewayPayment getPaymentStatus(String externalPaymentId);

    GatewayRefund refund(GatewayRefundRequest request);
}
