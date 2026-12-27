package com.example.mens_clothing_store.inventory.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InventoryMovementTest {

    private static final ProductVariant VARIANT =
            variant(100L, 5L, 7L, "1000.00", 5);

    @Test
    void acceptsReasonOfDatabaseColumnLength() {
        String reason = "a".repeat(255);

        InventoryMovement movement = movement(reason);

        assertThat(movement.getReason()).hasSize(255);
    }

    @Test
    void rejectsReasonLongerThanDatabaseColumn() {
        String reason = "a".repeat(256);

        assertThatThrownBy(() -> movement(reason))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Reason cannot exceed 255 characters");
    }

    @Test
    void saleMovementAllowsMissingCostPrice() {
        InventoryMovement movement = new InventoryMovement(
                VARIANT,
                InventoryMovementType.SALE,
                2,
                "Sale from reservation",
                10L,
                new BigDecimal("1000.00"),
                null,
                LocalDateTime.now()
        );

        assertThat(movement.getCostPrice()).isNull();
        assertThat(movement.getSalePrice()).isEqualByComparingTo("1000.00");
    }

    private InventoryMovement movement(String reason) {
        return new InventoryMovement(
                VARIANT,
                InventoryMovementType.RECEIPT,
                2,
                reason,
                null,
                null,
                null,
                LocalDateTime.now()
        );
    }
}
