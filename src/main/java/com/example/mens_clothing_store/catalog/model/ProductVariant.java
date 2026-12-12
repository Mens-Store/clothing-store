package com.example.mens_clothing_store.catalog.model;

import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Table(
        name = "product_variants",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_variant_sku",
                        columnNames = "sku"
                ),
                @UniqueConstraint(
                        name = "uk_product_color_size",
                        columnNames = {"product_color_id", "size_id"}
                )
        }
)
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String sku;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_color_id", nullable = false)
    private ProductColor productColor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "size_id", nullable = false)
    private Size size;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "is_default", nullable = false)
    private boolean defaultVariant;

    @OneToOne(
            mappedBy = "variant",
            fetch = FetchType.LAZY,
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private InventoryBalance inventoryBalance;


    public ProductVariant(
            ProductColor productColor,
            String sku,
            Size size,
            BigDecimal price
    ) {
        if (productColor == null) {
            throw new IllegalArgumentException(
                    "ProductColor cannot be null"
            );
        }

        validateSku(sku);
        validateSize(size);
        validatePrice(price);

        this.productColor = productColor;
        this.sku = sku.trim();
        this.size = size;
        this.price = price;
    }

    public void attachInventoryBalance(InventoryBalance balance) {
        if (balance == null) {
            throw new IllegalArgumentException(
                    "Balance cannot be null"
            );
        }

        this.inventoryBalance = balance;
        balance.setVariant(this);
    }

    public void setProductColor(ProductColor productColor) {
        this.productColor = productColor;
    }

    public void changePrice(BigDecimal newPrice) {
        validatePrice(newPrice);
        this.price = newPrice;
    }

    public void changeSku(String newSku) {
        validateSku(newSku);
        this.sku = newSku.trim();
    }

    public void deactivate() {
        this.active = false;
    }

    public void activate() {
        this.active = true;
    }

    private void validateProduct(Product product) {
        if (product == null) {
            throw new IllegalArgumentException(
                    "Product cannot be null"
            );
        }
    }

    private void validateSku(String sku) {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException(
                    "SKU cannot be blank"
            );
        }

        if (sku.trim().length() > 50) {
            throw new IllegalArgumentException(
                    "SKU cannot exceed 50 characters"
            );
        }
    }

    private void validateColor(Color color) {
        if (color == null) {
            throw new IllegalArgumentException(
                    "Color cannot be null"
            );
        }
    }

    private void validateSize(Size size) {
        if (size == null) {
            throw new IllegalArgumentException(
                    "Size cannot be null"
            );
        }
    }

    private void validatePrice(BigDecimal price) {
        if (price == null ||
                price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Price must be positive"
            );
        }
    }

    public void markAsDefault() {
        this.defaultVariant = true;
    }

    public void removeDefault() {
        this.defaultVariant = false;
    }
}