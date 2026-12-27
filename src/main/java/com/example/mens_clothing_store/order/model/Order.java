package com.example.mens_clothing_store.order.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.user.model.Users;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "orders",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_orders_order_number",
                        columnNames = "order_number"
                ),
                @UniqueConstraint(
                        name = "uk_orders_user_checkout_key",
                        columnNames = {"user_id", "checkout_key"}
                )
        },
        indexes = {
                @Index(name = "idx_orders_user_id", columnList = "user_id"),
                @Index(name = "idx_orders_status_payment_expires_at", columnList = "status,payment_expires_at")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, unique = true, length = 50)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    @Column(name = "items_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal itemsTotal = BigDecimal.ZERO;

    @Column(name = "delivery_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryCost = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @OneToMany(
            mappedBy = "order",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<OrderItem> items = new ArrayList<>();

    @OneToOne(
            mappedBy = "order",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    private Delivery delivery;

    @Column(name = "payment_expires_at", nullable = false)
    private LocalDateTime paymentExpiresAt;

    @Column(name = "checkout_key", length = 100)
    private String checkoutKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public Order(
            Users user,
            String orderNumber,
            LocalDateTime paymentExpiresAt,
            String checkoutKey
    ) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException("Order number cannot be blank");
        }

        if (paymentExpiresAt == null || !paymentExpiresAt.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Payment expiration must be in the future");
        }

        this.user = user;
        this.orderNumber = orderNumber.trim();
        this.paymentExpiresAt = paymentExpiresAt;
        this.checkoutKey = normalizeCheckoutKey(checkoutKey);
    }

    public Order(Users user, String orderNumber, LocalDateTime paymentExpiresAt) {
        this(user, orderNumber, paymentExpiresAt, null);
    }

    public OrderItem addItem(ProductVariant variant, int quantity) {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Cannot modify a non-pending order");
        }

        if (variant == null) {
            throw new IllegalArgumentException("Variant cannot be null");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }

        boolean duplicate = items.stream()
                .anyMatch(item -> item.getVariant().getId() != null
                        && item.getVariant().getId().equals(variant.getId()));

        if (duplicate) {
            throw new IllegalArgumentException("Variant is already present in the order");
        }

        OrderItem item = new OrderItem(this, variant, quantity);
        items.add(item);
        recalculateTotals();
        return item;
    }

    public void attachDelivery(Delivery delivery) {
        if (delivery == null) {
            throw new IllegalArgumentException("Delivery cannot be null");
        }

        if (delivery.getOrder() != this) {
            throw new IllegalArgumentException("Delivery belongs to another order");
        }

        this.delivery = delivery;
    }

    public void setDeliveryCost(BigDecimal deliveryCost) {
        validateNonNegative(deliveryCost, "Delivery cost");

        this.deliveryCost = deliveryCost;
        recalculateTotals();
    }

    public void applyDiscount(BigDecimal discount) {
        validateNonNegative(discount, "Discount");

        this.discount = discount;
        recalculateTotals();
    }

    public void markAsPaid() {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Order is not awaiting payment");
        }

        if (items.isEmpty()) {
            throw new IllegalStateException("Order must contain items");
        }

        status = OrderStatus.PAID;
    }

    public void startProcessing() {
        if (status != OrderStatus.PAID) {
            throw new IllegalStateException("Order must be paid first");
        }

        status = OrderStatus.PROCESSING;
    }

    public void markAsShipped() {
        if (status != OrderStatus.PROCESSING) {
            throw new IllegalStateException("Order is not being processed");
        }

        status = OrderStatus.SHIPPED;
    }

    public void markAsDelivered() {
        if (status != OrderStatus.SHIPPED) {
            throw new IllegalStateException("Order has not been shipped");
        }

        status = OrderStatus.DELIVERED;
    }

    public void cancel() {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException(
                    "Only an unpaid order can be cancelled"
            );
        }

        status = OrderStatus.CANCELLED;
    }

    public void markAsRefunded() {
        if (status != OrderStatus.PAID
                && status != OrderStatus.PROCESSING
                && status != OrderStatus.SHIPPED
                && status != OrderStatus.DELIVERED) {
            throw new IllegalStateException("Order cannot be refunded");
        }

        status = OrderStatus.REFUNDED;
    }

    public boolean isPaymentExpired(LocalDateTime now) {
        return status == OrderStatus.PENDING_PAYMENT
                && paymentExpiresAt != null
                && !paymentExpiresAt.isAfter(now);
    }

    public boolean isAwaitingPayment() {
        return status == OrderStatus.PENDING_PAYMENT;
    }

    private void recalculateTotals() {
        this.itemsTotal = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        this.totalAmount = itemsTotal
                .add(deliveryCost)
                .subtract(discount);

        if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Order total cannot be negative");
        }
    }

    private void validateNonNegative(BigDecimal value, String field) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(field + " cannot be negative");
        }
    }

    private String normalizeCheckoutKey(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String normalized = value.trim();

        if (normalized.length() > 100) {
            throw new IllegalArgumentException("Checkout key is too long");
        }

        return normalized;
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
