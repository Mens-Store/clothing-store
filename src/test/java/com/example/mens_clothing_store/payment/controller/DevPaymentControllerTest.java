package com.example.mens_clothing_store.payment.controller;

import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.gateway.FakePaymentGateway;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentStatus;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DevPaymentController.class)
@TestPropertySource(properties = {
        JwtTestSecrets.SECRET_PROPERTY,
        JwtTestSecrets.EXPIRATION_PROPERTY
})
@Import({
        SecurityConfiguration.class,
        JwtConfiguration.class,
        JwtFilter.class,
        JwtService.class,
        MyUserDetailsService.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        ApiErrorResponseWriter.class
})
class DevPaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FakePaymentGateway fakePaymentGateway;

    @MockitoBean
    private PaymentFlowService paymentFlowService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void simulateSuccessTriggersProviderStatusUpdate() throws Exception {
        when(paymentFlowService.handleProviderStatusUpdate("ext-1"))
                .thenReturn(paymentResponse(PaymentStatus.SUCCEEDED));

        mockMvc.perform(post("/api/dev/payments/ext-1/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(20))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));

        verify(fakePaymentGateway).simulateOutcome(
                "ext-1",
                GatewayPaymentStatus.SUCCEEDED
        );
        verify(paymentFlowService).handleProviderStatusUpdate("ext-1");
    }

    @Test
    void simulateFailureMarksProviderPaymentFailed() throws Exception {
        when(paymentFlowService.handleProviderStatusUpdate("ext-1"))
                .thenReturn(paymentResponse(PaymentStatus.FAILED));

        mockMvc.perform(post("/api/dev/payments/ext-1/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"FAILURE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        verify(fakePaymentGateway).simulateOutcome(
                "ext-1",
                GatewayPaymentStatus.FAILED
        );
    }

    @Test
    void simulateRejectsMissingOutcome() throws Exception {
        mockMvc.perform(post("/api/dev/payments/ext-1/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.outcome").isNotEmpty());

        verifyNoInteractions(fakePaymentGateway, paymentFlowService);
    }

    @Test
    void simulateReturnsNotFoundForUnknownPayment() throws Exception {
        org.mockito.Mockito.doThrow(new PaymentNotFoundException("Payment not found"))
                .when(fakePaymentGateway)
                .simulateOutcome("missing", GatewayPaymentStatus.SUCCEEDED);

        mockMvc.perform(post("/api/dev/payments/missing/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verifyNoInteractions(paymentFlowService);
    }

    private PaymentResponse paymentResponse(PaymentStatus status) {
        LocalDateTime now = LocalDateTime.now();
        return new PaymentResponse(
                20L,
                10L,
                PaymentProvider.FAKE,
                "ext-1",
                new BigDecimal("2000.00"),
                "RUB",
                status,
                "/api/dev/payments/ext-1/simulate",
                BigDecimal.ZERO,
                now,
                now,
                status == PaymentStatus.SUCCEEDED ? now : null,
                null
        );
    }
}
