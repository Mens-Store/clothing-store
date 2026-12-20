package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.order.OrderTestData;
import com.example.mens_clothing_store.order.dto.CheckoutResponse;
import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.payment.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceTest {

    private static final long USER_ID = 1L;
    private static final long ORDER_ID = 10L;
    private static final long PAYMENT_ID = 20L;

    @Mock
    private OrderService orderService;

    @Mock
    private PaymentService paymentService;

    @Mock
    private PaymentFlowService paymentFlowService;

    private CheckoutService service;

    @BeforeEach
    void setUp() {
        service = new CheckoutService(
                orderService,
                paymentService,
                paymentFlowService
        );
    }

    @Test
    void checkoutCreatesOrderAndInitiatesPayment() {
        OrderResponse order = orderResponse();
        PaymentResponse payment = paymentResponse();

        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).thenReturn(new OrderCreationResult(ORDER_ID, true));
        when(paymentFlowService.initiatePayment(ORDER_ID, "key-1"))
                .thenReturn(payment);
        when(orderService.getOwnedOrder(USER_ID, ORDER_ID)).thenReturn(order);

        CheckoutResponse response = service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        );

        assertThat(response.order()).isEqualTo(order);
        assertThat(response.payment()).isEqualTo(payment);
        verify(paymentFlowService).initiatePayment(ORDER_ID, "key-1");
        verify(paymentService, never()).findLatestPayment(any());
    }

    @Test
    void repeatedCheckoutWithSameKeyReturnsExistingOrderAndLatestPayment() {
        OrderResponse order = orderResponse();
        PaymentResponse payment = paymentResponse();

        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).thenReturn(new OrderCreationResult(ORDER_ID, false));
        when(paymentService.findLatestPayment(ORDER_ID))
                .thenReturn(Optional.of(payment));
        when(orderService.getOwnedOrder(USER_ID, ORDER_ID)).thenReturn(order);

        CheckoutResponse response = service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        );

        assertThat(response.order()).isEqualTo(order);
        assertThat(response.payment()).isEqualTo(payment);
        verifyNoInteractions(paymentFlowService);
    }

    @Test
    void repeatedCheckoutRecoversPaymentWhenExistingOrderHasNone() {
        OrderResponse order = orderResponse();
        PaymentResponse payment = paymentResponse();

        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).thenReturn(new OrderCreationResult(ORDER_ID, false));
        when(paymentService.findLatestPayment(ORDER_ID))
                .thenReturn(Optional.empty());
        when(paymentFlowService.initiatePayment(ORDER_ID, "key-1"))
                .thenReturn(payment);
        when(orderService.getOwnedOrder(USER_ID, ORDER_ID)).thenReturn(order);

        CheckoutResponse response = service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        );

        assertThat(response.payment()).isEqualTo(payment);
        verify(paymentFlowService).initiatePayment(ORDER_ID, "key-1");
    }

    @Test
    void checkoutRecoversFromUniqueConstraintRaceByReadingExistingOrder() {
        OrderResponse order = orderResponse();
        PaymentResponse payment = paymentResponse();

        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).thenThrow(new DataIntegrityViolationException("duplicate key"));
        when(orderService.findExistingCheckout(USER_ID, "key-1"))
                .thenReturn(Optional.of(new OrderCreationResult(ORDER_ID, false)));
        when(paymentService.findLatestPayment(ORDER_ID))
                .thenReturn(Optional.of(payment));
        when(orderService.getOwnedOrder(USER_ID, ORDER_ID)).thenReturn(order);

        CheckoutResponse response = service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        );

        assertThat(response.order()).isEqualTo(order);
        assertThat(response.payment()).isEqualTo(payment);
        verifyNoInteractions(paymentFlowService);
    }

    @Test
    void checkoutRethrowsIntegrityViolationWithoutIdempotencyKey() {
        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        )).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        )).isInstanceOf(DataIntegrityViolationException.class);

        verify(orderService, never()).findExistingCheckout(any(), any());
    }

    @Test
    void checkoutRethrowsIntegrityViolationWhenExistingOrderCannotBeFound() {
        when(orderService.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).thenThrow(new DataIntegrityViolationException("duplicate key"));
        when(orderService.findExistingCheckout(USER_ID, "key-1"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkout(
                USER_ID,
                OrderTestData.courierRequest(),
                "key-1"
        )).isInstanceOf(DataIntegrityViolationException.class);

        verifyNoInteractions(paymentFlowService);
    }

    private OrderResponse orderResponse() {
        LocalDateTime now = LocalDateTime.now();
        return new OrderResponse(
                ORDER_ID,
                "ORD-1",
                com.example.mens_clothing_store.order.model.OrderStatus.PENDING_PAYMENT,
                List.of(),
                new BigDecimal("2000.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("2000.00"),
                "Ivan Petrov",
                "+79991234567",
                "Moscow, Tverskaya, 1",
                null,
                now.plusMinutes(30),
                now,
                now
        );
    }

    private PaymentResponse paymentResponse() {
        LocalDateTime now = LocalDateTime.now();
        return new PaymentResponse(
                PAYMENT_ID,
                ORDER_ID,
                PaymentProvider.FAKE,
                "fake-pay-1",
                new BigDecimal("2000.00"),
                "RUB",
                PaymentStatus.PENDING,
                "/api/dev/payments/fake-pay-1/simulate",
                BigDecimal.ZERO,
                now,
                now,
                null,
                null
        );
    }
}
