package com.example.mens_clothing_store.catalog.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "product_images")
@Getter
@Setter
@NoArgsConstructor
public class ProductImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_color_id")
    private ProductColor productColor;

    @Column(nullable = false)
    private String storageKey;

    @Column(nullable = false)
    private Integer sortOrder;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    public ProductImage(
            Product product,
            ProductColor productColor,
            String storageKey
    ) {
        this.product = product;
        this.productColor = productColor;
        this.storageKey = storageKey;
    }
}