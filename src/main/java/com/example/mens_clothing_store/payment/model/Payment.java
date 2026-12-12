package com.example.mens_clothing_store.payment.model;

import com.example.mens_clothing_store.order.model.Order;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "payments",
        indexes = {
                @Index(name = "idx_payments_order_id", columnList = "order_id")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentProvider provider;

    @Column(name = "external_payment_id", length = 150)
    private String externalPaymentId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Version
    private Long version;

    public Payment(
            Order order,
            PaymentProvider provider,
            BigDecimal amount
    ) {
        if (order == null || provider == null) {
            throw new IllegalArgumentException("Order and provider are required");
        }

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive");
        }

        this.order = order;
        this.provider = provider;
        this.amount = amount;
    }

    public void assignExternalPaymentId(String externalPaymentId) {
        if (externalPaymentId == null || externalPaymentId.isBlank()) {
            throw new IllegalArgumentException(
                    "External payment ID cannot be blank"
            );
        }

        if (this.externalPaymentId != null) {
            throw new IllegalStateException(
                    "External payment ID is already assigned"
            );
        }

        this.externalPaymentId = externalPaymentId.trim();
    }

    public void markAsSucceeded() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment is not pending");
        }

        this.status = PaymentStatus.SUCCEEDED;
        this.paidAt = LocalDateTime.now();
    }

    public void markAsFailed() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment is not pending");
        }

        this.status = PaymentStatus.FAILED;
    }

    public void cancel() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment cannot be cancelled");
        }

        this.status = PaymentStatus.CANCELLED;
    }

    public void markAsRefunded() {
        if (status != PaymentStatus.SUCCEEDED) {
            throw new IllegalStateException("Only successful payment can be refunded");
        }

        this.status = PaymentStatus.REFUNDED;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
