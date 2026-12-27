package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.RefundNotAllowedException;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayRefund;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundRequest;
import com.example.mens_clothing_store.payment.gateway.GatewayRefundStatus;
import com.example.mens_clothing_store.payment.gateway.PaymentGateway;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundServiceTest {

    private static final long ORDER_ID = 10L;
    private static final long PAYMENT_ID = 20L;
    private static final long REFUND_ID = 40L;
    private static final BigDecimal AMOUNT = new BigDecimal("500.00");

    @Mock
    private PaymentService paymentService;

    @Mock
    private PaymentGateway paymentGateway;

    private RefundService service;

    @BeforeEach
    void setUp() {
        service = new RefundService(paymentService, paymentGateway);
    }

    @Test
    void refundPaymentCallsGatewayAndCompletesRefund() {
        RefundResponse response = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, false));
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenReturn(new GatewayRefund(
                        "ext-refund-1",
                        GatewayRefundStatus.SUCCEEDED
                ));
        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(response);

        RefundResponse result = service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        );

        assertThat(result).isEqualTo(response);

        ArgumentCaptor<GatewayRefundRequest> captor =
                ArgumentCaptor.forClass(GatewayRefundRequest.class);
        verify(paymentGateway).refund(captor.capture());
        GatewayRefundRequest request = captor.getValue();
        assertThat(request.idempotencyKey()).isEqualTo("ref-1");
        assertThat(request.externalPaymentId()).isEqualTo("ext-1");
        assertThat(request.amount()).isEqualByComparingTo("500.00");
        assertThat(request.currency()).isEqualTo("RUB");

        verify(paymentService).completeRefund(REFUND_ID, "ext-refund-1");
    }

    @Test
    void repeatedRefundWithSameKeyReturnsExistingWithoutGatewayCall() {
        RefundResponse response = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, true));
        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(response);

        RefundResponse result = service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        );

        assertThat(result).isEqualTo(response);
        verifyNoInteractions(paymentGateway);
        verify(paymentService, never()).getRefundGatewayData(any());
        verify(paymentService, never()).completeRefund(any(), any());
    }

    @Test
    void gatewayFailureRevertsRefundReservationAndThrows() {
        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, false));
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenThrow(new RuntimeException("timeout"));

        assertThatThrownBy(() -> service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        ))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Refund request failed at the payment provider");

        verify(paymentService).failRefund(REFUND_ID);
        verify(paymentService, never()).completeRefund(any(), any());
    }

    @Test
    void gatewayDeclinedRefundRevertsAndThrows() {
        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, false));
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenReturn(new GatewayRefund(null, GatewayRefundStatus.FAILED));

        assertThatThrownBy(() -> service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        ))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Payment provider rejected the refund");

        verify(paymentService).failRefund(REFUND_ID);
        verify(paymentService, never()).completeRefund(any(), any());
    }

    @Test
    void repeatedPendingRefundRetriesGatewayWithSameKeyAndCompletes() {
        RefundResponse pending = refundResponse(RefundStatus.PENDING, null);
        RefundResponse succeeded = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, true));
        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(pending, succeeded);
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenReturn(new GatewayRefund(
                        "ext-refund-1",
                        GatewayRefundStatus.SUCCEEDED
                ));

        RefundResponse result = service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        );

        assertThat(result).isEqualTo(succeeded);

        ArgumentCaptor<GatewayRefundRequest> captor =
                ArgumentCaptor.forClass(GatewayRefundRequest.class);
        verify(paymentGateway).refund(captor.capture());
        assertThat(captor.getValue().idempotencyKey()).isEqualTo("ref-1");
        verify(paymentService).completeRefund(REFUND_ID, "ext-refund-1");
        verify(paymentService, never()).failRefund(any());
    }

    @Test
    void repeatedPendingRefundKeepsPendingWhenGatewayFailsTransiently() {
        RefundResponse pending = refundResponse(RefundStatus.PENDING, null);

        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, true));
        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(pending);
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenThrow(new RuntimeException("timeout"));

        assertThatThrownBy(() -> service.refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "ref-1"
        ))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Refund request failed at the payment provider");

        verify(paymentService, never()).failRefund(any());
        verify(paymentService, never()).completeRefund(any(), any());
    }

    @Test
    void recoverPendingRefundCompletesProviderRefund() {
        RefundResponse pending = refundResponse(RefundStatus.PENDING, null);
        RefundResponse succeeded = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(pending, succeeded);
        when(paymentService.getRefundGatewayData(REFUND_ID))
                .thenReturn(new RefundGatewayData(
                        "ref-1",
                        "ext-1",
                        AMOUNT,
                        "RUB"
                ));
        when(paymentGateway.refund(any(GatewayRefundRequest.class)))
                .thenReturn(new GatewayRefund(
                        "ext-refund-1",
                        GatewayRefundStatus.SUCCEEDED
                ));

        RefundResponse result = service.recoverPendingRefund(REFUND_ID);

        assertThat(result).isEqualTo(succeeded);
        verify(paymentService).completeRefund(REFUND_ID, "ext-refund-1");
        verify(paymentService, never()).reserveRefund(any(), any(), any());
    }

    @Test
    void recoverAlreadyFinalizedRefundDoesNotCallGateway() {
        RefundResponse succeeded = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(succeeded);

        RefundResponse result = service.recoverPendingRefund(REFUND_ID);

        assertThat(result).isEqualTo(succeeded);
        verifyNoInteractions(paymentGateway);
        verify(paymentService, never()).completeRefund(any(), any());
    }

    @Test
    void refundOrderResolvesRefundablePayment() {
        RefundResponse response = refundResponse(RefundStatus.SUCCEEDED, "ext-refund-1");

        when(paymentService.findRefundablePaymentId(ORDER_ID))
                .thenReturn(PAYMENT_ID);
        when(paymentService.reserveRefund(PAYMENT_ID, AMOUNT, "ref-1"))
                .thenReturn(new RefundBooking(REFUND_ID, true));
        when(paymentService.getRefundResponse(REFUND_ID))
                .thenReturn(response);

        RefundResponse result = service.refundOrder(ORDER_ID, AMOUNT, "ref-1");

        assertThat(result).isEqualTo(response);
        verify(paymentService).findRefundablePaymentId(ORDER_ID);
        verify(paymentService).reserveRefund(PAYMENT_ID, AMOUNT, "ref-1");
        verifyNoInteractions(paymentGateway);
    }

    @Test
    void refundOrderPropagatesNotAllowed() {
        when(paymentService.findRefundablePaymentId(ORDER_ID))
                .thenThrow(new RefundNotAllowedException("Order has no refundable payment"));

        assertThatThrownBy(() -> service.refundOrder(
                ORDER_ID,
                AMOUNT,
                "ref-1"
        )).isInstanceOf(RefundNotAllowedException.class);

        verifyNoInteractions(paymentGateway);
        verify(paymentService, never()).reserveRefund(any(), any(), any());
    }

    private RefundResponse refundResponse(
            RefundStatus status,
            String externalRefundId
    ) {
        LocalDateTime now = LocalDateTime.now();
        return new RefundResponse(
                REFUND_ID,
                PAYMENT_ID,
                AMOUNT,
                "RUB",
                status,
                externalRefundId,
                now,
                now
        );
    }
}
