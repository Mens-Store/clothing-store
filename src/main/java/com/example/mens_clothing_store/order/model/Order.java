package com.example.mens_clothing_store.order.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.user.model.Users;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
                )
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public Order(Users user, String orderNumber) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException("Order number cannot be blank");
        }

        this.user = user;
        this.orderNumber = orderNumber.trim();
    }

//    public void addItem(ProductVariant variant, int quantity) {
//        if (status != OrderStatus.PENDING_PAYMENT) {
//            throw new IllegalStateException("Cannot modify a non-pending order");
//        }
//
//        OrderItem item = new OrderItem(this, variant, quantity);
//        items.add(item);
//
//        recalculateTotals();
//    }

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

    public void confirm() {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Order cannot be confirmed");
        }

        if (items.isEmpty()) {
            throw new IllegalStateException("Order must contain items");
        }

        status = OrderStatus.PENDING_PAYMENT;
    }

    public void markAsPaid() {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Order is not awaiting payment");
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
        if (status == OrderStatus.SHIPPED
                || status == OrderStatus.DELIVERED
                || status == OrderStatus.CANCELLED
                || status == OrderStatus.REFUNDED) {
            throw new IllegalStateException("Order cannot be cancelled");
        }

        status = OrderStatus.CANCELLED;
    }

    public void markAsRefunded() {
        if (status != OrderStatus.PAID
                && status != OrderStatus.PROCESSING
                && status != OrderStatus.DELIVERED) {
            throw new IllegalStateException("Order cannot be refunded");
        }

        status = OrderStatus.REFUNDED;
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