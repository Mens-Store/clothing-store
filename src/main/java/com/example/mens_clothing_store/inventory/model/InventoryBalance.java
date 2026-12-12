package com.example.mens_clothing_store.inventory.model;

import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(
        name = "inventory_balances",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_inventory_variant",
                        columnNames = "variant_id"
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "variant_id",
            nullable = false,
            unique = true
    )
    private ProductVariant variant;

    @Column(name = "stock_quantity", nullable = false)
    private Integer stockQuantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity = 0;

    @Column(name = "low_stock_threshold", nullable = false)
    private Integer lowStockThreshold = 3;

    @Column(precision = 10, scale = 2)
    private BigDecimal costPrice;

    @Version
    private Long version;

    public InventoryBalance(ProductVariant variant) {
        if (variant == null) {
            throw new IllegalArgumentException(
                    "Product variant cannot be null"
            );
        }

        this.variant = variant;
        this.stockQuantity = 0;
        this.reservedQuantity = 0;
        this.lowStockThreshold = 3;
    }

    public void setVariant(ProductVariant variant) {
        this.variant = variant;
    }

    public void setProduct(ProductVariant variant) {
        this.variant = variant;
    }

    public void receive(Integer quantity) {
        validatePositiveQuantity(quantity);
        this.stockQuantity += quantity;
    }

    public void writeOff(Integer quantity) {
        validatePositiveQuantity(quantity);
        validateAvailableStock(quantity);
        this.stockQuantity -= quantity;
    }

    public void adjustIncrease(Integer quantity) {
        validatePositiveQuantity(quantity);
        this.stockQuantity += quantity;
    }

    public void adjustDecrease(Integer quantity) {
        validatePositiveQuantity(quantity);
        validateAvailableStock(quantity);
        this.stockQuantity -= quantity;
    }

    public void updateLowStockThreshold(Integer threshold) {
        if (threshold == null || threshold < 0) {
            throw new IllegalArgumentException(
                    "Threshold cannot be negative"
            );
        }

        this.lowStockThreshold = threshold;
    }

    public void reserve(Integer quantity) {
        validatePositiveQuantity(quantity);
        validateAvailableStock(quantity);

        this.reservedQuantity += quantity;
    }

    public void releaseReservation(Integer quantity) {
        validatePositiveQuantity(quantity);
        validateReservedStock(quantity);

        this.reservedQuantity -= quantity;
    }

    public void consumeReservation(Integer quantity) {
        validatePositiveQuantity(quantity);
        validateReservedStock(quantity);

        if (stockQuantity < quantity) {
            throw new InsufficientStockException(
                    "Not enough physical stock"
            );
        }

        this.reservedQuantity -= quantity;
        this.stockQuantity -= quantity;
    }

    private void validateReservedStock(Integer quantity) {
        if (reservedQuantity < quantity) {
            throw new InsufficientStockException(
                    "Not enough reserved stock"
            );
        }
    }

    private void validateAvailableStock(Integer quantity) {
        if (getAvailableQuantity() < quantity) {
            throw new InsufficientStockException(
                    "Not enough available stock"
            );
        }
    }

    private void validatePositiveQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be positive"
            );
        }
    }

    public Integer getAvailableQuantity() {
        return stockQuantity - reservedQuantity;
    }
}