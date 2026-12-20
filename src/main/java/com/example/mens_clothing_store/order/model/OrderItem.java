package com.example.mens_clothing_store.order.model;

import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "order_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(name = "product_name", nullable = false, length = 150)
    private String productName;

    @Column(nullable = false, length = 50)
    private String sku;

    @Column(name = "color_name", nullable = false, length = 100)
    private String colorName;

    @Column(name = "size_name", nullable = false, length = 50)
    private String sizeName;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private Integer quantity;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    OrderItem(Order order, ProductVariant variant, int quantity) {
        if (order == null || variant == null) {
            throw new IllegalArgumentException("Order and variant are required");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }

        ProductColor productColor = variant.getProductColor();

        if (productColor == null || productColor.getProduct() == null) {
            throw new IllegalArgumentException("Variant product is required");
        }

        Product product = productColor.getProduct();

        if (!variant.isActive()) {
            throw new IllegalArgumentException("Variant is inactive");
        }

        if (!product.isActive()) {
            throw new IllegalArgumentException("Product is inactive");
        }

        if (variant.getSize() == null || productColor.getColor() == null) {
            throw new IllegalArgumentException("Variant attributes are required");
        }

        this.order = order;
        this.variant = variant;
        this.productName = product.getName();
        this.sku = variant.getSku();
        this.colorName = productColor.getColor().getName();
        this.sizeName = variant.getSize().getName();
        this.unitPrice = variant.getPrice();
        this.quantity = quantity;
        calculateSubtotal();
    }

    private void calculateSubtotal() {
        this.subtotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
