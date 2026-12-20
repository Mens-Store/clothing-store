package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.delivery.model.DeliveryProvider;
import com.example.mens_clothing_store.delivery.model.DeliveryStatus;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.OrderTestData;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.repository.PaymentRepository;
import com.example.mens_clothing_store.user.model.Users;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderExpirationServiceTest {

    private static final long ORDER_ID = 10L;
    private static final long VARIANT_ID = 100L;
    private static final long RESERVATION_ID = 30L;
    private static final long PAYMENT_ID = 20L;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Mock
    private InventoryReservationService reservationService;

    private OrderExpirationService service;

    @BeforeEach
    void setUp() {
        service = new OrderExpirationService(
                orderRepository,
                paymentRepository,
                reservationRepository,
                reservationService
        );
    }

    @Test
    void findExpiredOrderIdsDelegatesToRepository() {
        LocalDateTime now = LocalDateTime.now();
        when(orderRepository.findExpiredOrderIds(
                OrderStatus.PENDING_PAYMENT,
                now
        )).thenReturn(List.of(1L, 2L));

        assertThat(service.findExpiredOrderIds(now)).containsExactly(1L, 2L);
    }

    @Test
    void expireOrderCancelsOrderDeliveryReleasesReservationsAndCancelsPayments() {
        LocalDateTime now = LocalDateTime.now();
        Order order = expiredOrder();
        Delivery delivery = deliveryFor(order, now);
        order.attachDelivery(delivery);
        order.addItem(variant(VARIANT_ID, 5L, 7L, "1000.00", 5), 2);

        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                now.plusMinutes(30)
        );

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(reservationRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                ReservationStatus.ACTIVE
        )).thenReturn(List.of(reservation));
        when(paymentRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(List.of(payment));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));

        boolean expired = service.expireOrder(ORDER_ID, now);

        assertThat(expired).isTrue();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        verify(reservationService).releaseReservation(RESERVATION_ID);
    }

    @Test
    void expireOrderDoesNothingWhenPaymentWindowIsStillOpen() {
        LocalDateTime now = LocalDateTime.now();
        Order order = OrderTestData.pendingOrder(
                user(1L, "customer@example.com"),
                ORDER_ID,
                "ORD-1",
                now.plusMinutes(10),
                null
        );

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));

        boolean expired = service.expireOrder(ORDER_ID, now);

        assertThat(expired).isFalse();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(reservationService);
        verify(reservationRepository, never()).findAllByOrderIdAndStatus(
                ORDER_ID,
                ReservationStatus.ACTIVE
        );
    }

    @Test
    void expireOrderReturnsFalseWhenOrderIsMissing() {
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.empty());

        assertThat(service.expireOrder(ORDER_ID, LocalDateTime.now()))
                .isFalse();

        verifyNoInteractions(
                reservationRepository,
                reservationService,
                paymentRepository
        );
    }

    @Test
    void expireOrderSkipsAlreadyPaidOrder() {
        LocalDateTime now = LocalDateTime.now();
        Order order = expiredOrder();
        order.addItem(variant(VARIANT_ID, 5L, 7L, "1000.00", 5), 1);
        order.markAsPaid();

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));

        assertThat(service.expireOrder(ORDER_ID, now)).isFalse();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        verifyNoInteractions(reservationService);
    }

    private Order expiredOrder() {
        Users user = user(1L, "customer@example.com");
        Order order = OrderTestData.pendingOrder(
                user,
                ORDER_ID,
                "ORD-1",
                LocalDateTime.now().plusMinutes(30),
                null
        );
        ReflectionTestUtils.setField(
                order,
                "paymentExpiresAt",
                LocalDateTime.now().minusMinutes(1)
        );
        return order;
    }

    private Delivery deliveryFor(Order order, LocalDateTime now) {
        Delivery delivery = new Delivery(
                order,
                DeliveryProvider.CDEK,
                DeliveryMethod.COURIER,
                "Ivan Petrov",
                "+79991234567",
                "Russia",
                "Moscow",
                "Moscow",
                "101000",
                BigDecimal.ZERO
        );
        delivery.setCourierAddress("Tverskaya", "1", "10");
        return delivery;
    }
}
