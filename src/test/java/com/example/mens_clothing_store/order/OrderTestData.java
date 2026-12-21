package com.example.mens_clothing_store.order;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.delivery.model.DeliveryProvider;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.order.dto.CreateOrderRequest;
import com.example.mens_clothing_store.order.dto.DeliveryDetailsRequest;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.user.model.Users;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class OrderTestData {

    private OrderTestData() {
    }

    public static CreateOrderRequest courierRequest() {
        return new CreateOrderRequest(new DeliveryDetailsRequest(
                "Ivan Petrov",
                "+79991234567",
                DeliveryProvider.CDEK,
                DeliveryMethod.COURIER,
                "Russia",
                "Moscow",
                "Moscow",
                "101000",
                "Tverskaya",
                "1",
                "10",
                null,
                null,
                null,
                null,
                null
        ));
    }

    public static CreateOrderRequest pickupRequest() {
        return new CreateOrderRequest(new DeliveryDetailsRequest(
                "Ivan Petrov",
                "+79991234567",
                DeliveryProvider.RUSSIAN_POST,
                DeliveryMethod.PICKUP_POINT,
                "Russia",
                "Moscow",
                "Moscow",
                "101000",
                null,
                null,
                null,
                "PVZ-1",
                "Pickup point 1",
                "Tverskaya 1",
                new BigDecimal("55.7558000"),
                new BigDecimal("37.6173000")
        ));
    }

    public static Order pendingOrder(
            Users user,
            long id,
            String orderNumber,
            LocalDateTime paymentExpiresAt,
            String checkoutKey
    ) {
        Order order = new Order(user, orderNumber, paymentExpiresAt, checkoutKey);
        ReflectionTestUtils.setField(order, "id", id);
        return order;
    }

    public static Payment payment(
            Order order,
            long id,
            String idempotencyKey,
            String externalPaymentId
    ) {
        Payment payment = new Payment(
                order,
                PaymentProvider.FAKE,
                order.getTotalAmount(),
                "RUB",
                idempotencyKey
        );
        ReflectionTestUtils.setField(payment, "id", id);

        if (externalPaymentId != null) {
            payment.attachGatewayDetails(externalPaymentId, "/pay/" + externalPaymentId);
        }

        return payment;
    }

    public static InventoryReservation reservation(
            ProductVariant variant,
            long id,
            long orderId,
            int quantity,
            LocalDateTime expiresAt
    ) {
        InventoryReservation reservation = new InventoryReservation(
                variant,
                orderId,
                quantity,
                expiresAt
        );
        ReflectionTestUtils.setField(reservation, "id", id);
        return reservation;
    }
}
