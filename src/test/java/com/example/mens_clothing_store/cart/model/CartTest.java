package com.example.mens_clothing_store.cart.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.CartItemNotFoundException;
import com.example.mens_clothing_store.user.model.Users;
import org.junit.jupiter.api.Test;

import static com.example.mens_clothing_store.cart.CartTestData.addItem;
import static com.example.mens_clothing_store.cart.CartTestData.cart;
import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CartTest {

    private final Users user = user(1L, "customer@example.com");
    private final Cart cart = cart(user, 10L);
    private final ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);

    @Test
    void addItemCreatesNewItem() {
        CartItem item = cart.addItem(variant, 2);

        assertThat(cart.getItems()).containsExactly(item);
        assertThat(item.getVariant()).isSameAs(variant);
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(cart.getTotalQuantity()).isEqualTo(2);
    }

    @Test
    void addItemIncreasesQuantityOfExistingVariant() {
        CartItem first = cart.addItem(variant, 2);

        CartItem second = cart.addItem(variant, 3);

        assertThat(second).isSameAs(first);
        assertThat(cart.getItems()).hasSize(1);
        assertThat(first.getQuantity()).isEqualTo(5);
    }

    @Test
    void addItemRejectsInactiveVariant() {
        ProductVariant inactive = variant(101L, 1L, 1L, "1000.00", 10);
        inactive.deactivate();

        assertThatThrownBy(() -> cart.addItem(inactive, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Variant is inactive");

        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void addItemRejectsQuantityAboveLimit() {
        assertThatThrownBy(() -> cart.addItem(variant, 21))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must not exceed 20");

        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void addItemRejectsCumulativeQuantityAboveLimit() {
        CartItem item = addItem(cart, variant, 15, 1L);

        assertThatThrownBy(() -> cart.addItem(variant, 6))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must not exceed 20");

        assertThat(item.getQuantity()).isEqualTo(15);
        assertThat(cart.getItems()).hasSize(1);
    }

    @Test
    void changeQuantityUpdatesItem() {
        CartItem item = addItem(cart, variant, 1, 1L);

        CartItem changed = cart.changeQuantity(1L, 7);

        assertThat(changed).isSameAs(item);
        assertThat(item.getQuantity()).isEqualTo(7);
    }

    @Test
    void changeQuantityRejectsInvalidValues() {
        CartItem item = addItem(cart, variant, 1, 1L);

        assertThatThrownBy(() -> cart.changeQuantity(1L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must be positive");

        assertThatThrownBy(() -> cart.changeQuantity(1L, 21))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must not exceed 20");

        assertThat(item.getQuantity()).isEqualTo(1);
    }

    @Test
    void changeQuantityRejectsUnknownItem() {
        assertThatThrownBy(() -> cart.changeQuantity(999L, 1))
                .isInstanceOf(CartItemNotFoundException.class);
    }

    @Test
    void removeItemRemovesItFromCart() {
        CartItem item = addItem(cart, variant, 2, 1L);

        CartItem removed = cart.removeItem(1L);

        assertThat(removed).isSameAs(item);
        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void removeItemRejectsUnknownItem() {
        assertThatThrownBy(() -> cart.removeItem(999L))
                .isInstanceOf(CartItemNotFoundException.class);
    }
}
