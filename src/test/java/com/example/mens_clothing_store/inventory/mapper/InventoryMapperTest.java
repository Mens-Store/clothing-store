package com.example.mens_clothing_store.inventory.mapper;

import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.inventory.dto.response.InventoryMovementResponse;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryMapperTest {

    private final InventoryMapper mapper = new InventoryMapper();

    @Test
    void movementResponseUsesProductNameInsteadOfColorName() {
        Category category = new Category(
                "Shirts",
                "shirts",
                null,
                new ArrayList<>(),
                true
        );
        Product product = new Product(
                "Oxford Shirt",
                "Classic shirt",
                category,
                new BigDecimal("100.00")
        );
        Color color = new Color("Black", "BLACK", "#000000");
        ProductColor productColor = new ProductColor(product, color);
        Size size = new Size("M", 2);
        ProductVariant variant = new ProductVariant(
                productColor,
                "SHIRT-BLACK-M",
                size,
                new BigDecimal("120.00")
        );
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        InventoryMovement movement = new InventoryMovement(
                variant,
                InventoryMovementType.RECEIPT,
                5,
                "Initial stock",
                null,
                null,
                null,
                createdAt
        );

        InventoryMovementResponse response = mapper.toMovementResponse(movement);

        assertThat(response.productName())
                .isEqualTo("Oxford Shirt")
                .isNotEqualTo("Black");
        assertThat(response.sku()).isEqualTo("SHIRT-BLACK-M");
        assertThat(response.movementType()).isEqualTo(InventoryMovementType.RECEIPT);
        assertThat(response.quantity()).isEqualTo(5);
        assertThat(response.reason()).isEqualTo("Initial stock");
        assertThat(response.createdAt()).isEqualTo(createdAt);
    }
}
