package com.example.mens_clothing_store.inventory.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.persistence.*;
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
@Setter
@NoArgsConstructor
public class InventoryBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variant_id", nullable = false)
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

    @Transient
    public int getAvailableQuantity() {
        return stockQuantity - reservedQuantity;
    }
}
