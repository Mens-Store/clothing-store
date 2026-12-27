package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.OrderNotFoundException;
import com.example.mens_clothing_store.common.exception.PaymentConflictException;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.common.exception.PaymentVerificationException;
import com.example.mens_clothing_store.common.exception.RefundNotAllowedException;
import com.example.mens_clothing_store.inventory.dto.request.ConsumeReservationRequest;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.OrderTestData;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayPayment;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentStatus;
import com.example.mens_clothing_store.payment.mapper.PaymentMapper;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.model.Refund;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import com.example.mens_clothing_store.payment.repository.PaymentRepository;
import com.example.mens_clothing_store.payment.repository.RefundRepository;
import com.example.mens_clothing_store.user.model.Users;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final long USER_ID = 1L;
    private static final long ORDER_ID = 10L;
    private static final long PAYMENT_ID = 20L;
    private static final long RESERVATION_ID = 30L;
    private static final long REFUND_ID = 40L;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Mock
    private InventoryReservationService reservationService;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        PaymentProperties properties = new PaymentProperties(
                PaymentProvider.FAKE,
                "RUB",
                Duration.ofMinutes(30),
                60_000L
        );

        service = new PaymentService(
                paymentRepository,
                refundRepository,
                orderRepository,
                reservationRepository,
                reservationService,
                properties,
                new PaymentMapper()
        );
    }

    @Test
    void createOrGetPendingPaymentCreatesNewPendingPayment() {
        Order order = orderWithItem("ORD-1");
        stubNewPaymentCreation(order, 0L);

        PaymentAttempt attempt = service.createOrGetPendingPayment(
                ORDER_ID,
                "key-1"
        );

        assertThat(attempt.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(attempt.orderId()).isEqualTo(ORDER_ID);
        assertThat(attempt.orderNumber()).isEqualTo("ORD-1");
        assertThat(attempt.provider()).isEqualTo(PaymentProvider.FAKE);
        assertThat(attempt.amount()).isEqualByComparingTo("2000.00");
        assertThat(attempt.currency()).isEqualTo("RUB");
        assertThat(attempt.idempotencyKey()).isEqualTo("key-1");
        assertThat(attempt.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(attempt.externalPaymentId()).isNull();

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("2000.00");
    }

    @Test
    void createOrGetPendingPaymentIsIdempotentForSameKey() {
        Order order = orderWithItem("ORD-1");
        Payment existing = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdempotencyKey("key-1"))
                .thenReturn(Optional.of(existing));

        PaymentAttempt attempt = service.createOrGetPendingPayment(
                ORDER_ID,
                "key-1"
        );

        assertThat(attempt.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(attempt.externalPaymentId()).isEqualTo("ext-1");
        verify(paymentRepository, never()).save(any());
        verify(paymentRepository, never()).findFirstByOrderIdAndStatusOrderByIdDesc(
                any(),
                any()
        );
    }

    @Test
    void createOrGetPendingPaymentRejectsKeyUsedByAnotherOrder() {
        Order order = orderWithItem("ORD-1");
        Users users = user(USER_ID, "customer@example.com");
        Order otherOrder = OrderTestData.pendingOrder(
                users,
                99L,
                "ORD-OTHER",
                LocalDateTime.now().plusMinutes(30),
                null
        );
        otherOrder.addItem(variant(101L, 6L, 8L, "500.00", 5), 1);
        Payment otherPayment = OrderTestData.payment(
                otherOrder,
                PAYMENT_ID,
                "key-1",
                "ext-other"
        );

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdempotencyKey("key-1"))
                .thenReturn(Optional.of(otherPayment));

        assertThatThrownBy(() -> service.createOrGetPendingPayment(
                ORDER_ID,
                "key-1"
        )).isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void createOrGetPendingPaymentReturnsExistingPendingWhenNoKeyProvided() {
        Order order = orderWithItem("ORD-1");
        Payment pending = OrderTestData.payment(order, PAYMENT_ID, "key-old", "ext-1");

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(Optional.of(pending));

        PaymentAttempt attempt = service.createOrGetPendingPayment(ORDER_ID, null);

        assertThat(attempt.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(attempt.externalPaymentId()).isEqualTo("ext-1");
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createOrGetPendingPaymentGeneratesNextAttemptKeyForRetry() {
        Order order = orderWithItem("ORD-1");
        stubNewPaymentCreation(order, 1L);

        PaymentAttempt attempt = service.createOrGetPendingPayment(ORDER_ID, null);

        assertThat(attempt.idempotencyKey()).isEqualTo("ORD-1-pay-2");
    }

    @Test
    void createOrGetPendingPaymentRejectsPaidOrder() {
        Order order = orderWithItem("ORD-1");
        order.markAsPaid();

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdempotencyKey("key-new"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createOrGetPendingPayment(
                ORDER_ID,
                "key-new"
        )).isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void createOrGetPendingPaymentRejectsExpiredPaymentWindow() {
        Order order = orderWithItem("ORD-1");
        ReflectionTestUtils.setField(
                order,
                "paymentExpiresAt",
                LocalDateTime.now().minusMinutes(1)
        );

        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdempotencyKey("key-new"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createOrGetPendingPayment(
                ORDER_ID,
                "key-new"
        ))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessage("Payment window has expired");
    }

    @Test
    void createOrGetPendingPaymentRejectsUnknownOrder() {
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createOrGetPendingPayment(ORDER_ID, null))
                .isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    void attachGatewayDetailsStoresExternalIdAndPaymentUrl() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", null);

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));

        PaymentAttempt attempt = service.attachGatewayDetails(
                PAYMENT_ID,
                "ext-1",
                "https://pay.example/ext-1"
        );

        assertThat(attempt.externalPaymentId()).isEqualTo("ext-1");
        assertThat(attempt.paymentUrl()).isEqualTo("https://pay.example/ext-1");
    }

    @Test
    void attachGatewayDetailsRejectsNonPendingPayment() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", null);
        payment.markAsFailed();

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> service.attachGatewayDetails(
                PAYMENT_ID,
                "ext-1",
                "url"
        )).isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void failGatewayCreationCancelsOrderAndReleasesReservations() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", null);
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                order.getPaymentExpiresAt()
        );

        when(paymentRepository.findById(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(reservationRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                com.example.mens_clothing_store.inventory.model.ReservationStatus.ACTIVE
        )).thenReturn(List.of(reservation));
        when(paymentRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(List.of());

        service.failGatewayCreation(PAYMENT_ID);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(reservationService).releaseReservation(RESERVATION_ID);
    }

    @Test
    void failGatewayCreationDoesNotCancelOrderWhenGatewayIdAlreadyStored() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");

        when(paymentRepository.findById(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));

        service.failGatewayCreation(PAYMENT_ID);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(reservationService);
    }

    @Test
    void applyProviderResultSuccessConfirmsOrderAndConsumesReservations() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                order.getPaymentExpiresAt()
        );
        when(reservationRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(List.of(reservation));
        stubProviderResult(order, payment);

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.CONFIRMED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getPaidAt()).isNotNull();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        verify(reservationService).consumeReservation(
                eq(RESERVATION_ID),
                argThat((ConsumeReservationRequest request) ->
                        request.salePrice().compareTo(new BigDecimal("1000.00")) == 0
                )
        );
        verify(reservationService, never()).releaseReservation(any());
    }

    @Test
    void applyProviderResultDuplicateNotificationIsIdempotent() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                order.getPaymentExpiresAt()
        );
        when(reservationRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(List.of(reservation));
        stubProviderResult(order, payment);

        GatewayPayment succeeded = new GatewayPayment(
                "ext-1",
                null,
                GatewayPaymentStatus.SUCCEEDED,
                new BigDecimal("2000.00"),
                "RUB"
        );

        assertThat(service.applyProviderResult("ext-1", succeeded))
                .isEqualTo(ConfirmationOutcome.CONFIRMED);
        assertThat(service.applyProviderResult("ext-1", succeeded))
                .isEqualTo(ConfirmationOutcome.ALREADY_CONFIRMED);

        verify(reservationService, times(1)).consumeReservation(
                eq(RESERVATION_ID),
                any(ConsumeReservationRequest.class)
        );
    }

    @Test
    void applyProviderResultFailedMarksPaymentFailedAndKeepsOrderPending() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        stubProviderResult(order, payment);

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.FAILED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.FAILED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(reservationService);
    }

    @Test
    void applyProviderResultPendingKeepsPaymentPending() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        stubProviderResult(order, payment);

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.PENDING,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.PENDING);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void applyProviderResultRejectsAmountMismatch() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        stubProviderResult(order, payment);

        assertThatThrownBy(() -> service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("1999.99"),
                        "RUB"
                )
        )).isInstanceOf(PaymentVerificationException.class);
    }

    @Test
    void applyProviderResultRejectsCurrencyMismatch() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        stubProviderResult(order, payment);

        assertThatThrownBy(() -> service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "USD"
                )
        )).isInstanceOf(PaymentVerificationException.class);
    }

    @Test
    void applyProviderResultUnknownExternalIdIsNotFound() {
        when(paymentRepository.findByExternalPaymentId("missing"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyProviderResult(
                "missing",
                new GatewayPayment(
                        "missing",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        )).isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void applyProviderResultLateCaptureOnCancelledOrderRequiresRefund() {
        Order order = orderWithItem("ORD-1");
        order.cancel();
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        payment.cancel();
        stubProviderResult(order, payment);

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.REFUND_REQUIRED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verifyNoInteractions(reservationService);
    }

    @Test
    void applyProviderResultSuccessAfterExpiryCancelsOrderAndReleasesReservations() {
        Order order = orderWithItem("ORD-1");
        ReflectionTestUtils.setField(
                order,
                "paymentExpiresAt",
                LocalDateTime.now().minusMinutes(1)
        );
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                LocalDateTime.now().plusMinutes(1)
        );
        when(reservationRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(List.of(reservation));
        stubProviderResult(order, payment);
        when(reservationRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                com.example.mens_clothing_store.inventory.model.ReservationStatus.ACTIVE
        )).thenReturn(List.of(reservation));
        when(paymentRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(List.of());

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.REFUND_REQUIRED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verify(reservationService).releaseReservation(RESERVATION_ID);
        verify(reservationService, never()).consumeReservation(any(), any());
    }

    @Test
    void applyProviderResultSuccessWithReleasedReservationRequiresRefund() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        ProductVariant variant = order.getItems().get(0).getVariant();
        InventoryReservation reservation = OrderTestData.reservation(
                variant,
                RESERVATION_ID,
                ORDER_ID,
                2,
                order.getPaymentExpiresAt()
        );
        reservation.release();
        when(reservationRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(List.of(reservation));
        stubProviderResult(order, payment);
        when(reservationRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                com.example.mens_clothing_store.inventory.model.ReservationStatus.ACTIVE
        )).thenReturn(List.of());
        when(paymentRepository.findAllByOrderIdAndStatus(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(List.of());

        ConfirmationOutcome outcome = service.applyProviderResult(
                "ext-1",
                new GatewayPayment(
                        "ext-1",
                        null,
                        GatewayPaymentStatus.SUCCEEDED,
                        new BigDecimal("2000.00"),
                        "RUB"
                )
        );

        assertThat(outcome).isEqualTo(ConfirmationOutcome.REFUND_REQUIRED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(reservationService, never()).consumeReservation(any(), any());
    }

    @Test
    void reserveRefundPartialReservesAmountBeforeGatewayCall() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        stubRefundReservation(payment);

        RefundBooking booking = service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("500.00"),
                "ref-1"
        );

        assertThat(booking.existing()).isFalse();
        assertThat(booking.refundId()).isEqualTo(REFUND_ID);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("500.00");
        assertThat(payment.getRefundableAmount()).isEqualByComparingTo("1500.00");

        ArgumentCaptor<Refund> captor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).save(captor.capture());
        Refund refund = captor.getValue();
        assertThat(refund.getAmount()).isEqualByComparingTo("500.00");
        assertThat(refund.getCurrency()).isEqualTo("RUB");
        assertThat(refund.getIdempotencyKey()).isEqualTo("ref-1");
        assertThat(refund.getStatus()).isEqualTo(RefundStatus.PENDING);
    }

    @Test
    void reserveRefundFullMarksPaymentRefunded() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        stubRefundReservation(payment);

        service.reserveRefund(PAYMENT_ID, new BigDecimal("2000.00"), "ref-full");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("2000.00");
        assertThat(payment.isFullyRefunded()).isTrue();
    }

    @Test
    void reserveRefundIsIdempotentForSameKeyAndAmount() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        Refund existing = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(existing, "id", REFUND_ID);

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey("ref-1"))
                .thenReturn(Optional.of(existing));

        RefundBooking booking = service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("500.00"),
                "ref-1"
        );

        assertThat(booking.existing()).isTrue();
        assertThat(booking.refundId()).isEqualTo(REFUND_ID);
        verify(refundRepository, never()).save(any());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void reserveRefundRejectsSameKeyWithDifferentAmount() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        Refund existing = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(existing, "id", REFUND_ID);

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey("ref-1"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("600.00"),
                "ref-1"
        )).isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void reserveRefundRequiresIdempotencyKey() {
        assertThatThrownBy(() -> service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("500.00"),
                " "
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Idempotency-Key header is required for refunds");

        verifyNoInteractions(paymentRepository, refundRepository);
    }

    @Test
    void reserveRefundRejectsAmountExceedingRefundable() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey("ref-big"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("2000.01"),
                "ref-big"
        )).isInstanceOf(RefundNotAllowedException.class);

        verify(refundRepository, never()).save(any());
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void reserveRefundRejectsPendingPayment() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey("ref-1"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("500.00"),
                "ref-1"
        )).isInstanceOf(RefundNotAllowedException.class);
    }

    @Test
    void reserveRefundRejectsSecondRefundExceedingRemainingAmount() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        payment.registerRefund(new BigDecimal("1500.00"), LocalDateTime.now());

        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey("ref-2"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserveRefund(
                PAYMENT_ID,
                new BigDecimal("600.00"),
                "ref-2"
        )).isInstanceOf(RefundNotAllowedException.class);
    }

    @Test
    void failRefundRevertsReservedAmountAndMarksRefundFailed() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        payment.registerRefund(new BigDecimal("500.00"), LocalDateTime.now());
        Refund refund = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(refundRepository.findByIdForUpdate(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));

        service.failRefund(REFUND_ID);

        assertThat(refund.getStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("0");
        assertThat(payment.getRefundedAt()).isNull();
    }

    @Test
    void completeRefundFullMarksOrderRefunded() {
        Order order = orderWithItem("ORD-1");
        order.markAsPaid();
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        payment.markAsSucceeded();
        payment.registerRefund(new BigDecimal("2000.00"), LocalDateTime.now());
        Refund refund = new Refund(
                payment,
                new BigDecimal("2000.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(refundRepository.findByIdForUpdate(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));

        service.completeRefund(REFUND_ID, "ext-refund-1");

        assertThat(refund.getStatus()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(refund.getExternalRefundId()).isEqualTo("ext-refund-1");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
    }

    @Test
    void completeRefundFullMarksShippedOrderRefunded() {
        Order order = orderWithItem("ORD-1");
        order.markAsPaid();
        order.startProcessing();
        order.markAsShipped();
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        payment.markAsSucceeded();
        payment.registerRefund(new BigDecimal("2000.00"), LocalDateTime.now());
        Refund refund = new Refund(
                payment,
                new BigDecimal("2000.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(refundRepository.findByIdForUpdate(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));

        service.completeRefund(REFUND_ID, "ext-refund-1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REFUNDED);
    }

    @Test
    void completeRefundPartialKeepsOrderPaid() {
        Order order = orderWithItem("ORD-1");
        order.markAsPaid();
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");
        payment.markAsSucceeded();
        payment.registerRefund(new BigDecimal("500.00"), LocalDateTime.now());
        Refund refund = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(refundRepository.findByIdForUpdate(REFUND_ID))
                .thenReturn(Optional.of(refund));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));

        service.completeRefund(REFUND_ID, "ext-refund-1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void completeRefundIsIdempotentWhenAlreadySucceeded() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        Refund refund = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);
        refund.markAsSucceeded("ext-refund-1");

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));

        service.completeRefund(REFUND_ID, "ext-refund-1");

        verify(paymentRepository, never()).findByIdForUpdate(any());
        verify(orderRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void findRefundablePaymentIdReturnsSuccessfulPayment() {
        Payment payment = OrderTestData.payment(
                orderWithItem("ORD-1"),
                PAYMENT_ID,
                "key-1",
                "ext-1"
        );

        when(orderRepository.existsById(ORDER_ID)).thenReturn(true);
        when(paymentRepository.findFirstByOrderIdAndStatusInOrderByIdDesc(
                eq(ORDER_ID),
                any()
        )).thenReturn(Optional.of(payment));

        assertThat(service.findRefundablePaymentId(ORDER_ID))
                .isEqualTo(PAYMENT_ID);
    }

    @Test
    void findRefundablePaymentIdRejectsMissingOrderOrPayment() {
        when(orderRepository.existsById(ORDER_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.findRefundablePaymentId(ORDER_ID))
                .isInstanceOf(OrderNotFoundException.class);

        when(orderRepository.existsById(ORDER_ID)).thenReturn(true);
        when(paymentRepository.findFirstByOrderIdAndStatusInOrderByIdDesc(
                eq(ORDER_ID),
                any()
        )).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findRefundablePaymentId(ORDER_ID))
                .isInstanceOf(RefundNotAllowedException.class);
    }

    @Test
    void getLatestPaymentForOrderRejectsForeignOrder() {
        when(orderRepository.existsByIdAndUserId(ORDER_ID, USER_ID))
                .thenReturn(false);

        assertThatThrownBy(() -> service.getLatestPaymentForOrder(
                USER_ID,
                ORDER_ID
        )).isInstanceOf(OrderNotFoundException.class);

        verifyNoInteractions(paymentRepository);
    }

    @Test
    void getLatestPaymentForOrderReturnsMappedPayment() {
        Order order = orderWithItem("ORD-1");
        Payment payment = OrderTestData.payment(order, PAYMENT_ID, "key-1", "ext-1");

        when(orderRepository.existsByIdAndUserId(ORDER_ID, USER_ID))
                .thenReturn(true);
        when(paymentRepository.findFirstByOrderIdOrderByIdDesc(ORDER_ID))
                .thenReturn(Optional.of(payment));

        PaymentResponse response = service.getLatestPaymentForOrder(
                USER_ID,
                ORDER_ID
        );

        assertThat(response.id()).isEqualTo(PAYMENT_ID);
        assertThat(response.orderId()).isEqualTo(ORDER_ID);
        assertThat(response.externalPaymentId()).isEqualTo("ext-1");
        assertThat(response.paymentUrl()).isEqualTo("/pay/ext-1");
    }

    @Test
    void getRefundGatewayDataReturnsPaymentDetails() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        Refund refund = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));

        RefundGatewayData data = service.getRefundGatewayData(REFUND_ID);

        assertThat(data.idempotencyKey()).isEqualTo("ref-1");
        assertThat(data.externalPaymentId()).isEqualTo("ext-1");
        assertThat(data.amount()).isEqualByComparingTo("500.00");
        assertThat(data.currency()).isEqualTo("RUB");
    }

    @Test
    void getRefundResponseMapsEntity() {
        Order order = orderWithItem("ORD-1");
        Payment payment = succeededPayment(order);
        Refund refund = new Refund(
                payment,
                new BigDecimal("500.00"),
                "RUB",
                "ref-1"
        );
        ReflectionTestUtils.setField(refund, "id", REFUND_ID);

        when(refundRepository.findById(REFUND_ID))
                .thenReturn(Optional.of(refund));

        RefundResponse response = service.getRefundResponse(REFUND_ID);

        assertThat(response.id()).isEqualTo(REFUND_ID);
        assertThat(response.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(response.status()).isEqualTo(RefundStatus.PENDING);
    }

    private Order orderWithItem(String orderNumber) {
        Users users = user(USER_ID, "customer@example.com");
        Order order = OrderTestData.pendingOrder(
                users,
                ORDER_ID,
                orderNumber,
                LocalDateTime.now().plusMinutes(30),
                null
        );
        order.addItem(variant(100L, 5L, 7L, "1000.00", 5), 2);
        return order;
    }

    private Payment succeededPayment(Order order) {
        Payment payment = OrderTestData.payment(
                order,
                PAYMENT_ID,
                "key-1",
                "ext-1"
        );
        payment.markAsSucceeded();
        return payment;
    }

    private void stubNewPaymentCreation(Order order, long existingPayments) {
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByOrderIdAndStatusOrderByIdDesc(
                ORDER_ID,
                PaymentStatus.PENDING
        )).thenReturn(Optional.empty());
        org.mockito.Mockito.lenient()
                .when(paymentRepository.countByOrderId(ORDER_ID))
                .thenReturn(existingPayments);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
            return payment;
        });
    }

    private void stubProviderResult(
            Order order,
            Payment payment
    ) {
        when(paymentRepository.findByExternalPaymentId("ext-1"))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
    }

    private void stubRefundReservation(Payment payment) {
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID))
                .thenReturn(Optional.of(payment));
        when(refundRepository.findByIdempotencyKey(any()))
                .thenReturn(Optional.empty());
        when(refundRepository.save(any(Refund.class))).thenAnswer(invocation -> {
            Refund refund = invocation.getArgument(0);
            ReflectionTestUtils.setField(refund, "id", REFUND_ID);
            return refund;
        });
    }
}
