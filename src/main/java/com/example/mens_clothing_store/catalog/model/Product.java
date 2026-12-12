package com.example.mens_clothing_store.catalog.model;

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
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "base_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @OneToMany(
            mappedBy = "product",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<ProductColor> colors = new ArrayList<>();

    @OneToMany(
            mappedBy = "product",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<ProductImage> images = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Product(
            String name,
            String description,
            Category category,
            BigDecimal basePrice
    ) {
        changeName(name);
        changeDescription(description);
        changeCategory(category);
        changeBasePrice(basePrice);
    }

    public void addColor(ProductColor productColor) {
        if (productColor == null) {
            throw new IllegalArgumentException(
                    "ProductColor cannot be null"
            );
        }

        if (productColor.getProduct() != this) {
            throw new IllegalArgumentException(
                    "ProductColor belongs to another product"
            );
        }

        boolean alreadyExists = colors.stream()
                .anyMatch(existing ->
                        existing.getColor().getId()
                                .equals(productColor.getColor().getId())
                );

        if (alreadyExists) {
            throw new IllegalArgumentException(
                    "This color already exists for the product"
            );
        }

        colors.add(productColor);
    }

    public void changeName(String newName) {
        if (newName == null || newName.isBlank()) {
            throw new IllegalArgumentException("Product name cannot be empty");
        }

        String normalizedName = newName.trim();

        if (normalizedName.length() > 150) {
            throw new IllegalArgumentException("Product name is too long");
        }

        this.name = normalizedName;
    }

    public void changeDescription(String newDescription) {
        this.description = newDescription == null
                ? null
                : newDescription.trim();
    }

    public void changeCategory(Category newCategory) {
        if (newCategory == null) {
            throw new IllegalArgumentException("Category cannot be null");
        }

        this.category = newCategory;
    }

    public void changeBasePrice(BigDecimal newPrice) {
        if (newPrice == null || newPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Base price must be greater than zero");
        }

        this.basePrice = newPrice;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public void addImage(ProductImage image) {
        if (image.getProductColor() != null
                && image.getProductColor().getProduct() != this) {
            throw new IllegalArgumentException(
                    "Image color belongs to another product"
            );
        }

        if (images.size() >= 10) {
            throw new IllegalStateException("Product cannot have more than 10 images");
        }

        if (images.contains(image)) {
            throw new IllegalStateException("Image is already attached to this product");
        }



        images.add(image);
        image.setProduct(this);
    }

    public void removeImage(ProductImage image) {
        if (image == null || !images.contains(image)) {
            throw new IllegalArgumentException("Image does not belong to this product");
        }

        images.remove(image);
        image.setProduct(null);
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