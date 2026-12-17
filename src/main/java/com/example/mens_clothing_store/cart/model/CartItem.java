package com.example.mens_clothing_store.cart.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "cart_items",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_cart_items_cart_variant",
                        columnNames = {"cart_id", "variant_id"}
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem {

    public static final int MAX_QUANTITY = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    CartItem(Cart cart, ProductVariant variant, int quantity) {
        if (cart == null || variant == null) {
            throw new IllegalArgumentException("Cart and variant are required");
        }

        this.cart = cart;
        this.variant = variant;
        changeQuantity(quantity);
    }

    public void changeQuantity(int quantity) {
        validateQuantity(quantity);
        this.quantity = quantity;
    }

    public void increaseQuantity(int amount) {
        validateQuantity(amount);
        int newQuantity = Math.addExact(this.quantity, amount);
        validateQuantity(newQuantity);
        this.quantity = newQuantity;
    }

    public void decreaseQuantity(int amount) {
        validateQuantity(amount);

        if (amount >= this.quantity) {
            throw new IllegalArgumentException(
                    "Resulting quantity must be positive"
            );
        }

        this.quantity -= amount;
    }

    private void validateQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }

        if (quantity > MAX_QUANTITY) {
            throw new IllegalArgumentException(
                    "Quantity must not exceed " + MAX_QUANTITY
            );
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