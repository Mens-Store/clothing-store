package com.example.mens_clothing_store.payment.dto;

import com.example.mens_clothing_store.payment.model.RefundStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RefundResponse(

        Long id,
        Long paymentId,
        BigDecimal amount,
        String currency,
        RefundStatus status,
        String externalRefundId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt

) {}
