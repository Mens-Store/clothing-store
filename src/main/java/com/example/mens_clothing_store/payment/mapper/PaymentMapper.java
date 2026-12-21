package com.example.mens_clothing_store.payment.mapper;

import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.Refund;
import org.springframework.stereotype.Component;

@Component
public class PaymentMapper {

    public PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrder().getId(),
                payment.getProvider(),
                payment.getExternalPaymentId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getPaymentUrl(),
                payment.getRefundedAmount(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                payment.getPaidAt(),
                payment.getRefundedAt()
        );
    }

    public RefundResponse toResponse(Refund refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getPayment().getId(),
                refund.getAmount(),
                refund.getCurrency(),
                refund.getStatus(),
                refund.getExternalRefundId(),
                refund.getCreatedAt(),
                refund.getUpdatedAt()
        );
    }
}
