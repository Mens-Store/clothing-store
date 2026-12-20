package com.example.mens_clothing_store.payment.dto;

import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(

        Long id,
        Long orderId,
        PaymentProvider provider,
        String externalPaymentId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String paymentUrl,
        BigDecimal refundedAmount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime paidAt,
        LocalDateTime refundedAt

) {}
