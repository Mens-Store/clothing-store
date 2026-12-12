package com.example.mens_clothing_store.catalog.model;


import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "product_colors",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_product_color",
                        columnNames = {"product_id", "color_id"}
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductColor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "color_id", nullable = false)
    private Color color;

    @OneToMany(
            mappedBy = "productColor",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<ProductVariant> variants = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public ProductColor(Product product, Color color) {
        if (product == null || color == null) {
            throw new IllegalArgumentException(
                    "Product and color cannot be null"
            );
        }

        this.product = product;
        this.color = color;
    }

    public void addVariant(ProductVariant variant) {
        if (variant == null) {
            throw new IllegalArgumentException(
                    "Variant cannot be null"
            );
        }
        if (variant.getProductColor() != this) {
            throw new IllegalArgumentException(
                    "Variant belongs to another product color"
            );
        }

        if (variants.contains(variant)) {
            return;
        }

        variants.add(variant);
        variant.setProductColor(this);

        if (variants.stream().noneMatch(
                ProductVariant::isDefaultVariant
        )) {
            variant.markAsDefault();
        }
    }

    public void changeDefaultVariant(ProductVariant newDefaultVariant) {
        if (newDefaultVariant == null) {
            throw new IllegalArgumentException(
                    "Default variant cannot be null"
            );
        }

        if (!variants.contains(newDefaultVariant)) {
            throw new IllegalArgumentException(
                    "Variant does not belong to this color"
            );
        }

        if (!newDefaultVariant.isActive()) {
            throw new IllegalStateException(
                    "Inactive variant cannot be default"
            );
        }

        variants.forEach(ProductVariant::removeDefault);
        newDefaultVariant.markAsDefault();
    }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}