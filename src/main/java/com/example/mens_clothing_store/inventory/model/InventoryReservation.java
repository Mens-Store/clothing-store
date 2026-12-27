package com.example.mens_clothing_store.inventory.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.InventoryConflictException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_reservations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(nullable = false)
    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public InventoryReservation(
            ProductVariant variant,
            Long orderId,
            Integer quantity,
            LocalDateTime expiresAt
    ) {
        if (variant == null) {
            throw new IllegalArgumentException("Variant cannot be null");
        }

        if (orderId == null) {
            throw new IllegalArgumentException("Order ID cannot be null");
        }

        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be positive"
            );
        }

        if (expiresAt == null || !expiresAt.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException(
                    "Expiration date must be in the future"
            );
        }

        this.variant = variant;
        this.orderId = orderId;
        this.quantity = quantity;
        this.expiresAt = expiresAt;
        this.createdAt = LocalDateTime.now();
        this.status = ReservationStatus.ACTIVE;
    }

    public void release() {
        validateActive();

        this.status = ReservationStatus.RELEASED;
    }

    public void expire(LocalDateTime now) {
        validateActive();

        if (expiresAt.isAfter(now)) {
            throw new InventoryConflictException(
                    "Reservation has not expired"
            );
        }

        this.status = ReservationStatus.EXPIRED;
    }

    public void consume(LocalDateTime now) {
        validateActive();

        if (!expiresAt.isAfter(now)) {
            throw new InventoryConflictException(
                    "Reservation has expired"
            );
        }

        this.status = ReservationStatus.CONSUMED;
    }

    private void validateActive() {
        if (status != ReservationStatus.ACTIVE) {
            throw new InventoryConflictException(
                    "Reservation is not active"
            );
        }
    }
}