package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayPayment;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentRequest;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentStatus;
import com.example.mens_clothing_store.payment.gateway.PaymentGateway;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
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
class PaymentFlowServiceTest {

    private static final long ORDER_ID = 10L;
    private static final long PAYMENT_ID = 20L;
    private static final BigDecimal AMOUNT = new BigDecimal("2000.00");

    @Mock
    private PaymentService paymentService;

    @Mock
    private RefundService refundService;

    @Mock
    private PaymentGateway paymentGateway;

    private PaymentFlowService service;

    @BeforeEach
    void setUp() {
        service = new PaymentFlowService(
                paymentService,
                refundService,
                paymentGateway
        );
    }

    @Test
    void initiatePaymentCallsGatewayAndAttachesProviderDetails() {
        PaymentAttempt pendingAttempt = attempt(PaymentStatus.PENDING, null);
        PaymentAttempt attachedAttempt = attempt(PaymentStatus.PENDING, "ext-1");
        PaymentResponse response = paymentResponse(PaymentStatus.PENDING, "0");

        when(paymentService.createOrGetPendingPayment(ORDER_ID, "key-1"))
                .thenReturn(pendingAttempt);
        when(paymentGateway.provider()).thenReturn(PaymentProvider.FAKE);
        when(paymentGateway.createPayment(any(GatewayPaymentRequest.class)))
                .thenReturn(new GatewayPayment(
                        "ext-1",
                        "/pay/ext-1",
                        GatewayPaymentStatus.PENDING,
                        AMOUNT,
                        "RUB"
                ));
        when(paymentService.attachGatewayDetails(
                PAYMENT_ID,
                "ext-1",
                "/pay/ext-1"
        )).thenReturn(attachedAttempt);
        when(paymentService.getPaymentResponse(PAYMENT_ID))
                .thenReturn(response);

        PaymentResponse result = service.initiatePayment(ORDER_ID, "key-1");

        assertThat(result).isEqualTo(response);

        ArgumentCaptor<GatewayPaymentRequest> captor =
                ArgumentCaptor.forClass(GatewayPaymentRequest.class);
        verify(paymentGateway).createPayment(captor.capture());
        GatewayPaymentRequest request = captor.getValue();
        assertThat(request.idempotencyKey()).isEqualTo("key-1");
        assertThat(request.orderId()).isEqualTo(ORDER_ID);
        assertThat(request.orderNumber()).isEqualTo("ORD-1");
        assertThat(request.amount()).isEqualByComparingTo("2000.00");
        assertThat(request.currency()).isEqualTo("RUB");

        verify(paymentService).attachGatewayDetails(
                PAYMENT_ID,
                "ext-1",
                "/pay/ext-1"
        );
    }

    @Test
    void initiatePaymentReturnsExistingPaymentWithoutCallingGateway() {
        PaymentAttempt attempt = attempt(PaymentStatus.PENDING, "ext-1");
        PaymentResponse response = paymentResponse(PaymentStatus.PENDING, "0");

        when(paymentService.createOrGetPendingPayment(ORDER_ID, "key-1"))
                .thenReturn(attempt);
        when(paymentService.getPaymentResponse(PAYMENT_ID))
                .thenReturn(response);

        PaymentResponse result = service.initiatePayment(ORDER_ID, "key-1");

        assertThat(result).isEqualTo(response);
        verifyNoInteractions(paymentGateway);
        verify(paymentService, never()).attachGatewayDetails(any(), any(), any());
    }

    @Test
    void initiatePaymentCompensatesWhenGatewayFails() {
        PaymentAttempt pendingAttempt = attempt(PaymentStatus.PENDING, null);

        when(paymentService.createOrGetPendingPayment(ORDER_ID, "key-1"))
                .thenReturn(pendingAttempt);
        when(paymentGateway.provider()).thenReturn(PaymentProvider.FAKE);
        when(paymentGateway.createPayment(any(GatewayPaymentRequest.class)))
                .thenThrow(new RuntimeException("connection timeout"));

        assertThatThrownBy(() -> service.initiatePayment(ORDER_ID, "key-1"))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessage("Failed to create a payment at the payment provider");

        verify(paymentService).failGatewayCreation(PAYMENT_ID);
        verify(paymentService, never()).attachGatewayDetails(any(), any(), any());
    }

    @Test
    void initiatePaymentCompensatesWhenGatewayReturnsNoExternalId() {
        PaymentAttempt pendingAttempt = attempt(PaymentStatus.PENDING, null);

        when(paymentService.createOrGetPendingPayment(ORDER_ID, "key-1"))
                .thenReturn(pendingAttempt);
        when(paymentGateway.provider()).thenReturn(PaymentProvider.FAKE);
        when(paymentGateway.createPayment(any(GatewayPaymentRequest.class)))
                .thenReturn(new GatewayPayment(
                        " ",
                        null,
                        GatewayPaymentStatus.PENDING,
                        AMOUNT,
                        "RUB"
                ));

        assertThatThrownBy(() -> service.initiatePayment(ORDER_ID, "key-1"))
                .isInstanceOf(PaymentGatewayException.class);

        verify(paymentService).failGatewayCreation(PAYMENT_ID);
    }

    @Test
    void initiatePaymentRejectsMismatchedConfiguredProvider() {
        PaymentAttempt attempt = new PaymentAttempt(
                PAYMENT_ID,
                ORDER_ID,
                "ORD-1",
                PaymentProvider.TBANK,
                AMOUNT,
                "RUB",
                "key-1",
                PaymentStatus.PENDING,
                null,
                null
        );

        when(paymentService.createOrGetPendingPayment(ORDER_ID, "key-1"))
                .thenReturn(attempt);
        when(paymentGateway.provider()).thenReturn(PaymentProvider.FAKE);

        assertThatThrownBy(() -> service.initiatePayment(ORDER_ID, "key-1"))
                .isInstanceOf(PaymentGatewayException.class);

        verify(paymentService).failGatewayCreation(PAYMENT_ID);
        verifyNoInteractions(refundService);
    }

    @Test
    void handleProviderStatusUpdateConfirmed() {
        GatewayPayment gatewayPayment = gatewayStatus(GatewayPaymentStatus.SUCCEEDED);
        PaymentResponse response = paymentResponse(PaymentStatus.SUCCEEDED, "0");

        when(paymentGateway.getPaymentStatus("ext-1")).thenReturn(gatewayPayment);
        when(paymentService.applyProviderResult("ext-1", gatewayPayment))
                .thenReturn(ConfirmationOutcome.CONFIRMED);
        when(paymentService.getPaymentByExternalId("ext-1"))
                .thenReturn(response);

        PaymentResponse result = service.handleProviderStatusUpdate("ext-1");

        assertThat(result.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        verifyNoInteractions(refundService);
    }

    @Test
    void handleProviderStatusUpdateDuplicateDoesNotRefund() {
        GatewayPayment gatewayPayment = gatewayStatus(GatewayPaymentStatus.SUCCEEDED);
        PaymentResponse response = paymentResponse(PaymentStatus.SUCCEEDED, "0");

        when(paymentGateway.getPaymentStatus("ext-1")).thenReturn(gatewayPayment);
        when(paymentService.applyProviderResult("ext-1", gatewayPayment))
                .thenReturn(ConfirmationOutcome.ALREADY_CONFIRMED);
        when(paymentService.getPaymentByExternalId("ext-1"))
                .thenReturn(response);

        PaymentResponse result = service.handleProviderStatusUpdate("ext-1");

        assertThat(result.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        verifyNoInteractions(refundService);
    }

    @Test
    void handleProviderStatusUpdateFailedDoesNotRefund() {
        GatewayPayment gatewayPayment = gatewayStatus(GatewayPaymentStatus.FAILED);
        PaymentResponse response = paymentResponse(PaymentStatus.FAILED, "0");

        when(paymentGateway.getPaymentStatus("ext-1")).thenReturn(gatewayPayment);
        when(paymentService.applyProviderResult("ext-1", gatewayPayment))
                .thenReturn(ConfirmationOutcome.FAILED);
        when(paymentService.getPaymentByExternalId("ext-1"))
                .thenReturn(response);

        PaymentResponse result = service.handleProviderStatusUpdate("ext-1");

        assertThat(result.status()).isEqualTo(PaymentStatus.FAILED);
        verifyNoInteractions(refundService);
    }

    @Test
    void handleProviderStatusUpdateLateCaptureTriggersAutomaticRefund() {
        GatewayPayment gatewayPayment = gatewayStatus(GatewayPaymentStatus.SUCCEEDED);
        PaymentResponse captured = paymentResponse(PaymentStatus.SUCCEEDED, "0");
        PaymentResponse refunded = paymentResponse(PaymentStatus.REFUNDED, "2000.00");

        when(paymentGateway.getPaymentStatus("ext-1")).thenReturn(gatewayPayment);
        when(paymentService.applyProviderResult("ext-1", gatewayPayment))
                .thenReturn(ConfirmationOutcome.REFUND_REQUIRED);
        when(paymentService.getPaymentByExternalId("ext-1"))
                .thenReturn(captured, refunded);

        PaymentResponse result = service.handleProviderStatusUpdate("ext-1");

        assertThat(result.status()).isEqualTo(PaymentStatus.REFUNDED);
        verify(refundService).refundPayment(
                PAYMENT_ID,
                AMOUNT,
                "late-refund-ext-1"
        );
    }

    @Test
    void handleProviderStatusUpdatePropagatesGatewayFailure() {
        when(paymentGateway.getPaymentStatus("ext-1"))
                .thenThrow(new PaymentGatewayException("provider down"));

        assertThatThrownBy(() -> service.handleProviderStatusUpdate("ext-1"))
                .isInstanceOf(PaymentGatewayException.class);

        verifyNoInteractions(paymentService, refundService);
    }

    private PaymentAttempt attempt(PaymentStatus status, String externalPaymentId) {
        return new PaymentAttempt(
                PAYMENT_ID,
                ORDER_ID,
                "ORD-1",
                PaymentProvider.FAKE,
                AMOUNT,
                "RUB",
                "key-1",
                status,
                externalPaymentId,
                externalPaymentId != null ? "/pay/" + externalPaymentId : null
        );
    }

    private GatewayPayment gatewayStatus(GatewayPaymentStatus status) {
        return new GatewayPayment("ext-1", null, status, AMOUNT, "RUB");
    }

    private PaymentResponse paymentResponse(
            PaymentStatus status,
            String refundedAmount
    ) {
        LocalDateTime now = LocalDateTime.now();
        return new PaymentResponse(
                PAYMENT_ID,
                ORDER_ID,
                PaymentProvider.FAKE,
                "ext-1",
                AMOUNT,
                "RUB",
                status,
                "/pay/ext-1",
                new BigDecimal(refundedAmount),
                now,
                now,
                null,
                null
        );
    }
}
