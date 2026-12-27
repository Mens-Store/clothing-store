package com.example.mens_clothing_store.inventory.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_movements")
@Getter
@NoArgsConstructor
public class InventoryMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false)
    private InventoryMovementType movementType;

    @Column(nullable = false)
    private Integer quantity;

    @Column(nullable = false)
    private String reason;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "sale_price", precision = 10, scale = 2)
    private BigDecimal salePrice;

    @Column(name = "cost_price", precision = 10, scale = 2)
    private BigDecimal costPrice;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public InventoryMovement(
            ProductVariant variant,
            InventoryMovementType movementType,
            Integer quantity,
            String reason,
            Long orderId,
            BigDecimal salePrice,
            BigDecimal costPrice,
            LocalDateTime createdAt
    ) {
        validateVariant(variant);
        validateMovementType(movementType);
        validateQuantity(quantity);
        validateReason(reason);
        validateCreatedAt(createdAt);
        validatePrices(movementType, salePrice, costPrice);

        this.variant = variant;
        this.movementType = movementType;
        this.quantity = quantity;
        this.reason = reason.trim();
        this.orderId = orderId;
        this.salePrice = salePrice;
        this.costPrice = costPrice;
        this.createdAt = createdAt;
    }

    public void updateCostPrice(BigDecimal newCostPrice) {
        if (newCostPrice == null ||
                newCostPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Cost price cannot be negative"
            );
        }

        this.costPrice = newCostPrice;
    }

    private void validateVariant(ProductVariant variant) {
        if (variant == null) {
            throw new IllegalArgumentException(
                    "Product variant cannot be null"
            );
        }
    }

    private void validateMovementType(
            InventoryMovementType movementType
    ) {
        if (movementType == null) {
            throw new IllegalArgumentException(
                    "Movement type cannot be null"
            );
        }
    }

    private void validateQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be positive"
            );
        }
    }

    private void validateReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Reason cannot be empty"
            );
        }

        if (reason.trim().length() > 255) {
            throw new IllegalArgumentException(
                    "Reason cannot exceed 255 characters"
            );
        }
    }

    private void validateCreatedAt(LocalDateTime createdAt) {
        if (createdAt == null) {
            throw new IllegalArgumentException(
                    "Creation date cannot be null"
            );
        }
    }

    private void validatePrices(
            InventoryMovementType type,
            BigDecimal salePrice,
            BigDecimal costPrice
    ) {
        if (type == InventoryMovementType.SALE) {
            if (salePrice == null ||
                    salePrice.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "Sale price must be positive"
                );
            }

            // Unknown cost price is allowed (null) and excluded from
            // profit analytics until a costing strategy is implemented.
            if (costPrice != null &&
                    costPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Cost price must be non-negative"
                );
            }
        }
    }
}