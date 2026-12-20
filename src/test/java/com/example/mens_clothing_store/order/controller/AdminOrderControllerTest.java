package com.example.mens_clothing_store.order.controller;

import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.RefundNotAllowedException;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import com.example.mens_clothing_store.payment.service.RefundService;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminOrderController.class)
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
class AdminOrderControllerTest {

    private static final long ORDER_ID = 10L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private RefundService refundService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void anonymousCannotRefund() throws Exception {
        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(refundService);
    }

    @Test
    void customerCannotRefund() throws Exception {
        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.CUSTOMER))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(refundService);
    }

    @Test
    void managerCannotRefund() throws Exception {
        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.MANAGER))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(refundService);
    }

    @Test
    void adminRefundsOrderIdempotently() throws Exception {
        when(refundService.refundOrder(
                ORDER_ID,
                new BigDecimal("500.00"),
                "refund-key-1"
        )).thenReturn(refundResponse());

        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.ADMIN))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(40))
                .andExpect(jsonPath("$.paymentId").value(20))
                .andExpect(jsonPath("$.amount").value(500.0))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.externalRefundId").value("fake-refund-1"));

        verify(refundService).refundOrder(
                ORDER_ID,
                new BigDecimal("500.00"),
                "refund-key-1"
        );
    }

    @Test
    void refundWithoutIdempotencyKeyIsRejectedByServiceWithBadRequest() throws Exception {
        when(refundService.refundOrder(eq(ORDER_ID), any(), org.mockito.ArgumentMatchers.isNull()))
                .thenThrow(new IllegalArgumentException(
                        "Idempotency-Key header is required for refunds"
                ));

        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Idempotency-Key header is required for refunds"));
    }

    @Test
    void refundRejectsInvalidAmount() throws Exception {
        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.ADMIN))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.amount").isNotEmpty());

        verifyNoInteractions(refundService);
    }

    @Test
    void refundReturnsConflictWhenRefundIsNotAllowed() throws Exception {
        when(refundService.refundOrder(eq(ORDER_ID), any(), eq("refund-key-1")))
                .thenThrow(new RefundNotAllowedException("Refund amount exceeds the remaining refundable amount"));

        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.ADMIN))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void refundReturnsBadGatewayWhenProviderFails() throws Exception {
        when(refundService.refundOrder(eq(ORDER_ID), any(), eq("refund-key-1")))
                .thenThrow(new PaymentGatewayException("Payment provider rejected the refund"));

        mockMvc.perform(post("/api/admin/orders/10/refund")
                        .header("Authorization", bearer(UserRole.ADMIN))
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    private String bearer(UserRole role) {
        String email = role.name().toLowerCase(Locale.ROOT) + "@example.com";
        Users user = Users.register(email, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", 1L);
        user.changeRole(role);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        return "Bearer " + jwtService.generateToken(email);
    }

    private RefundResponse refundResponse() {
        LocalDateTime now = LocalDateTime.now();
        return new RefundResponse(
                40L,
                20L,
                new BigDecimal("500.00"),
                "RUB",
                RefundStatus.SUCCEEDED,
                "fake-refund-1",
                now,
                now
        );
    }
}
