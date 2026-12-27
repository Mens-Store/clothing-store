package com.example.mens_clothing_store.order.model;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.user.model.Users;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    private static final Users USER = user(1L, "customer@example.com");

    @Test
    void snapshotsItemPriceAtCreationTime() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30)
        );

        OrderItem item = order.addItem(variant, 2);
        variant.changePrice(new java.math.BigDecimal("2500.00"));

        assertThat(item.getUnitPrice()).isEqualByComparingTo("1000.00");
        assertThat(item.getSubtotal()).isEqualByComparingTo("2000.00");
        assertThat(order.getItemsTotal()).isEqualByComparingTo("2000.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("2000.00");
    }

    @Test
    void calculatesTotalWithDeliveryCostAndDiscount() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30)
        );
        order.addItem(variant, 1);

        order.setDeliveryCost(new java.math.BigDecimal("300.00"));
        order.applyDiscount(new java.math.BigDecimal("100.00"));

        assertThat(order.getItemsTotal()).isEqualByComparingTo("1000.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("1200.00");
    }

    @Test
    void rejectsDuplicateVariantInOrder() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30)
        );
        order.addItem(variant, 1);

        assertThatThrownBy(() -> order.addItem(variant, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInactiveVariantWhenAddingItem() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        variant.deactivate();
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30)
        );

        assertThatThrownBy(() -> order.addItem(variant, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Variant is inactive");
    }

    @Test
    void rejectsExpirationInThePast() {
        assertThatThrownBy(() -> new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().minusMinutes(1)
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void paidOrderCannotBeCancelledOrPaidAgain() {
        Order order = paidOrder();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThatThrownBy(order::cancel)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(order::markAsPaid)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pendingOrderCanBeCancelledOnlyOnce() {
        Order order = pendingOrder();
        order.cancel();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThatThrownBy(order::cancel)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void paidOrderCanMoveToRefunded() {
        Order order = paidOrder();
        order.markAsRefunded();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
    }

    @Test
    void shippedOrderCanMoveToRefunded() {
        Order order = paidOrder();
        order.startProcessing();
        order.markAsShipped();
        order.markAsRefunded();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
    }

    @Test
    void pendingOrderCannotBeRefunded() {
        Order order = pendingOrder();

        assertThatThrownBy(order::markAsRefunded)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void detectsExpiredPaymentWindow() {
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusSeconds(1)
        );

        assertThat(order.isPaymentExpired(LocalDateTime.now().minusMinutes(1)))
                .isFalse();
        assertThat(order.isPaymentExpired(LocalDateTime.now().plusMinutes(1)))
                .isTrue();

        order.addItem(variant(100L, 5L, 7L, "1000.00", 5), 1);
        order.markAsPaid();

        assertThat(order.isPaymentExpired(LocalDateTime.now().plusMinutes(1)))
                .isFalse();
    }

    private Order pendingOrder() {
        Order order = new Order(
                USER,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30)
        );
        order.addItem(variant(100L, 5L, 7L, "1000.00", 5), 1);
        return order;
    }

    private Order paidOrder() {
        Order order = pendingOrder();
        order.markAsPaid();
        return order;
    }
}
