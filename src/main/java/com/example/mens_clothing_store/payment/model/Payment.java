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
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_payments_external_id",
                        columnNames = "external_payment_id"
                ),
                @UniqueConstraint(
                        name = "uk_payments_idempotency_key",
                        columnNames = "idempotency_key"
                )
        },
        indexes = {
                @Index(name = "idx_payments_order_id", columnList = "order_id"),
                @Index(name = "idx_payments_status", columnList = "status")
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

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "payment_url", length = 500)
    private String paymentUrl;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "refunded_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @Version
    private Long version;

    public Payment(
            Order order,
            PaymentProvider provider,
            BigDecimal amount,
            String currency,
            String idempotencyKey
    ) {
        if (order == null || provider == null) {
            throw new IllegalArgumentException("Order and provider are required");
        }

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive");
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

        this.order = order;
        this.provider = provider;
        this.amount = amount;
        this.currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
        this.idempotencyKey = idempotencyKey.trim();
    }

    public void attachGatewayDetails(
            String externalPaymentId,
            String paymentUrl
    ) {
        if (externalPaymentId == null || externalPaymentId.isBlank()) {
            throw new IllegalArgumentException(
                    "External payment ID cannot be blank"
            );
        }

        String normalizedId = externalPaymentId.trim();

        if (this.externalPaymentId != null
                && !this.externalPaymentId.equals(normalizedId)) {
            throw new IllegalStateException(
                    "External payment ID is already assigned"
            );
        }

        this.externalPaymentId = normalizedId;

        if (paymentUrl != null && !paymentUrl.isBlank()) {
            this.paymentUrl = paymentUrl.trim();
        }
    }

    public void markAsSucceeded() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment is not pending");
        }

        this.status = PaymentStatus.SUCCEEDED;
        this.paidAt = LocalDateTime.now();
    }

    /**
     * Records a payment captured by the provider after this side had already
     * failed or cancelled it (for example a late webhook after order expiry).
     * The caller must compensate the captured money with a refund.
     */
    public void markAsSucceededLate() {
        if (status != PaymentStatus.PENDING
                && status != PaymentStatus.FAILED
                && status != PaymentStatus.CANCELLED) {
            throw new IllegalStateException("Payment cannot accept a late capture");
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

    public void registerRefund(BigDecimal refundAmount, LocalDateTime refundedAt) {
        if (status != PaymentStatus.SUCCEEDED
                && status != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new IllegalStateException("Only successful payment can be refunded");
        }

        if (refundAmount == null
                || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }

        BigDecimal remaining = getRefundableAmount();

        if (refundAmount.compareTo(remaining) > 0) {
            throw new IllegalArgumentException("Refund amount exceeds remaining amount");
        }

        this.refundedAmount = this.refundedAmount.add(refundAmount);
        this.refundedAt = refundedAt;

        this.status = this.refundedAmount.compareTo(amount) == 0
                ? PaymentStatus.REFUNDED
                : PaymentStatus.PARTIALLY_REFUNDED;
    }

    public void revertRefund(BigDecimal refundAmount) {
        if (refundAmount == null
                || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }

        if (this.refundedAmount.compareTo(refundAmount) < 0) {
            throw new IllegalStateException(
                    "Refund amount exceeds recorded refunded amount"
            );
        }

        this.refundedAmount = this.refundedAmount.subtract(refundAmount);
        recalculateRefundStatus();
    }

    /**
     * Recomputes the refund state from the total refunded/reserved amount.
     * Called after a refund is completed or its reservation is reverted, so
     * concurrently pending refunds always leave a consistent payment state.
     */
    public void recalculateRefundStatus() {
        if (status != PaymentStatus.SUCCEEDED
                && status != PaymentStatus.PARTIALLY_REFUNDED
                && status != PaymentStatus.REFUNDED) {
            throw new IllegalStateException(
                    "Only a captured payment has a refund state"
            );
        }

        if (refundedAmount.compareTo(BigDecimal.ZERO) <= 0) {
            this.refundedAmount = BigDecimal.ZERO;
            this.refundedAt = null;
            this.status = PaymentStatus.SUCCEEDED;
        } else if (refundedAmount.compareTo(amount) >= 0) {
            this.refundedAmount = amount;
            this.status = PaymentStatus.REFUNDED;
        } else {
            this.status = PaymentStatus.PARTIALLY_REFUNDED;
        }
    }

    public BigDecimal getRefundableAmount() {
        return amount.subtract(refundedAmount);
    }

    public boolean isFullyRefunded() {
        return status == PaymentStatus.REFUNDED;
    }

    public boolean isPending() {
        return status == PaymentStatus.PENDING;
    }

    public boolean isSucceeded() {
        return status == PaymentStatus.SUCCEEDED
                || status == PaymentStatus.PARTIALLY_REFUNDED
                || status == PaymentStatus.REFUNDED;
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
