package com.example.mens_clothing_store.payment.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "refunds",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_refunds_idempotency_key",
                        columnNames = "idempotency_key"
                ),
                @UniqueConstraint(
                        name = "uk_refunds_external_id",
                        columnNames = "external_refund_id"
                )
        },
        indexes = {
                @Index(name = "idx_refunds_payment_id", columnList = "payment_id")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RefundStatus status = RefundStatus.PENDING;

    @Column(name = "external_refund_id", length = 150)
    private String externalRefundId;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public Refund(
            Payment payment,
            BigDecimal amount,
            String currency,
            String idempotencyKey
    ) {
        if (payment == null) {
            throw new IllegalArgumentException("Payment cannot be null");
        }

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }

        if (currency == null || currency.isBlank() || currency.length() != 3) {
            throw new IllegalArgumentException("Currency must be a three-letter code");
        }

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key is required");
        }

        if (idempotencyKey.trim().length() > 100) {
            throw new IllegalArgumentException("Idempotency key is too long");
        }

        this.payment = payment;
        this.amount = amount;
        this.currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
        this.idempotencyKey = idempotencyKey.trim();
    }

    public void markAsSucceeded(String externalRefundId) {
        if (status != RefundStatus.PENDING) {
            throw new IllegalStateException("Refund is not pending");
        }

        if (externalRefundId == null || externalRefundId.isBlank()) {
            throw new IllegalArgumentException("External refund ID cannot be blank");
        }

        this.externalRefundId = externalRefundId.trim();
        this.status = RefundStatus.SUCCEEDED;
    }

    public void markAsFailed() {
        if (status != RefundStatus.PENDING) {
            throw new IllegalStateException("Refund is not pending");
        }

        this.status = RefundStatus.FAILED;
    }

    public boolean isPending() {
        return status == RefundStatus.PENDING;
    }

    public boolean isSucceeded() {
        return status == RefundStatus.SUCCEEDED;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
