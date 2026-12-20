package com.example.mens_clothing_store.order.controller;

import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.OrderNotFoundException;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.service.OrderService;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.payment.service.PaymentService;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OrderController.class)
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
class OrderControllerTest {

    private static final long USER_ID = 1L;
    private static final long ORDER_ID = 10L;
    private static final String EMAIL = "customer@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private PaymentFlowService paymentFlowService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void anonymousCannotAccessOrders() throws Exception {
        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/orders/10"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/orders/10/payment"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/orders/10/payments"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(orderService, paymentService, paymentFlowService);
    }

    @Test
    void getOrdersReturnsCurrentUsersOrders() throws Exception {
        PagedModel<OrderResponse> page = new PagedModel<>(
                new PageImpl<>(
                        List.of(orderResponse()),
                        PageRequest.of(0, 20),
                        1
                )
        );
        when(orderService.getOwnedOrders(eq(USER_ID), any(Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(10))
                .andExpect(jsonPath("$.content[0].orderNumber").value("ORD-1"))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        verify(orderService).getOwnedOrders(eq(USER_ID), any(Pageable.class));
    }

    @Test
    void getOrderReturnsOwnedOrder() throws Exception {
        when(orderService.getOwnedOrder(USER_ID, ORDER_ID))
                .thenReturn(orderResponse());

        mockMvc.perform(get("/api/orders/10")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.orderNumber").value("ORD-1"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
    }

    @Test
    void getOrderReturnsNotFoundForForeignOrder() throws Exception {
        when(orderService.getOwnedOrder(USER_ID, 99L))
                .thenThrow(new OrderNotFoundException("Order not found"));

        mockMvc.perform(get("/api/orders/99")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Order not found"));
    }

    @Test
    void getPaymentReturnsLatestPaymentForOwnedOrder() throws Exception {
        when(paymentService.getLatestPaymentForOrder(USER_ID, ORDER_ID))
                .thenReturn(paymentResponse());

        mockMvc.perform(get("/api/orders/10/payment")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(20))
                .andExpect(jsonPath("$.orderId").value(10))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void getPaymentReturnsNotFoundForForeignOrder() throws Exception {
        when(paymentService.getLatestPaymentForOrder(USER_ID, 99L))
                .thenThrow(new OrderNotFoundException("Order not found"));

        mockMvc.perform(get("/api/orders/99/payment")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void getPaymentReturnsNotFoundWhenOrderHasNoPayments() throws Exception {
        when(paymentService.getLatestPaymentForOrder(USER_ID, ORDER_ID))
                .thenThrow(new PaymentNotFoundException("Payment not found"));

        mockMvc.perform(get("/api/orders/10/payment")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Payment not found"));
    }

    @Test
    void initiatePaymentChecksOwnershipAndReturnsPayment() throws Exception {
        when(paymentFlowService.initiatePayment(ORDER_ID, "pay-key"))
                .thenReturn(paymentResponse());

        mockMvc.perform(post("/api/orders/10/payments")
                        .header("Authorization", bearer())
                        .header("Idempotency-Key", "pay-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(20))
                .andExpect(jsonPath("$.paymentUrl")
                        .value("/api/dev/payments/fake-pay-1/simulate"));

        verify(orderService).ensureOwned(USER_ID, ORDER_ID);
        verify(paymentFlowService).initiatePayment(ORDER_ID, "pay-key");
    }

    @Test
    void initiatePaymentRejectsForeignOrderBeforeCallingPaymentFlow() throws Exception {
        doThrow(new OrderNotFoundException("Order not found"))
                .when(orderService).ensureOwned(USER_ID, 99L);

        mockMvc.perform(post("/api/orders/99/payments")
                        .header("Authorization", bearer())
                        .header("Idempotency-Key", "pay-key"))
                .andExpect(status().isNotFound());

        verifyNoInteractions(paymentFlowService);
        verifyNoInteractions(paymentService);
    }

    @Test
    void initiatePaymentReturnsBadGatewayWhenProviderFails() throws Exception {
        when(paymentFlowService.initiatePayment(eq(ORDER_ID), any()))
                .thenThrow(new PaymentGatewayException("Payment provider is unavailable"));

        mockMvc.perform(post("/api/orders/10/payments")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    private String bearer() {
        Users user = Users.register(EMAIL, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        return "Bearer " + jwtService.generateToken(EMAIL);
    }

    private OrderResponse orderResponse() {
        LocalDateTime now = LocalDateTime.now();
        return new OrderResponse(
                ORDER_ID,
                "ORD-1",
                OrderStatus.PENDING_PAYMENT,
                List.of(),
                new BigDecimal("2000.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("2000.00"),
                "Ivan Petrov",
                "+79991234567",
                "Russia, Moscow, Moscow, Tverskaya, 1, 10",
                null,
                now.plusMinutes(30),
                now,
                now
        );
    }

    private PaymentResponse paymentResponse() {
        LocalDateTime now = LocalDateTime.now();
        return new PaymentResponse(
                20L,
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
