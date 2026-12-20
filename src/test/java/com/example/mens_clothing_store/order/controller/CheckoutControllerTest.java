package com.example.mens_clothing_store.order.controller;

import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.EmptyCartException;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.order.dto.CheckoutResponse;
import com.example.mens_clothing_store.order.dto.CreateOrderRequest;
import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.service.CheckoutService;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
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
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CheckoutController.class)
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
class CheckoutControllerTest {

    private static final long USER_ID = 1L;
    private static final String EMAIL = "customer@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CheckoutService checkoutService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void anonymousCannotCheckout() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(checkoutService);
    }

    @Test
    void checkoutReturnsCreatedOrderAndPayment() throws Exception {
        when(checkoutService.checkout(
                eq(USER_ID),
                any(CreateOrderRequest.class),
                eq("checkout-key-1")
        )).thenReturn(checkoutResponse());

        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .header("Idempotency-Key", "checkout-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.id").value(10))
                .andExpect(jsonPath("$.order.orderNumber").value("ORD-1"))
                .andExpect(jsonPath("$.order.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.order.totalAmount").value(2000.0))
                .andExpect(jsonPath("$.payment.id").value(20))
                .andExpect(jsonPath("$.payment.status").value("PENDING"))
                .andExpect(jsonPath("$.payment.paymentUrl")
                        .value("/api/dev/payments/fake-pay-1/simulate"));

        verify(checkoutService).checkout(
                eq(USER_ID),
                any(CreateOrderRequest.class),
                eq("checkout-key-1")
        );
    }

    @Test
    void checkoutRejectsRequestWithoutDelivery() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors.delivery").isNotEmpty());

        verifyNoInteractions(checkoutService);
    }

    @Test
    void checkoutRejectsInvalidDeliveryDetails() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "delivery": {
                                    "recipientName": "",
                                    "recipientPhone": "not-a-phone",
                                    "provider": "CDEK",
                                    "method": "COURIER",
                                    "country": "Russia",
                                    "city": "Moscow"
                                  }
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors['delivery.recipientName']").isNotEmpty())
                .andExpect(jsonPath("$.validationErrors['delivery.recipientPhone']").isNotEmpty());

        verifyNoInteractions(checkoutService);
    }

    @Test
    void checkoutReturnsConflictForEmptyCart() throws Exception {
        when(checkoutService.checkout(
                eq(USER_ID),
                any(CreateOrderRequest.class),
                any()
        )).thenThrow(new EmptyCartException("Cart is empty"));

        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Cart is empty"));
    }

    @Test
    void checkoutReturnsConflictForInsufficientStock() throws Exception {
        when(checkoutService.checkout(
                eq(USER_ID),
                any(CreateOrderRequest.class),
                any()
        )).thenThrow(new InsufficientStockException("Insufficient stock for SKU SKU-100"));

        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void checkoutReturnsBadGatewayWhenPaymentProviderFails() throws Exception {
        when(checkoutService.checkout(
                eq(USER_ID),
                any(CreateOrderRequest.class),
                any()
        )).thenThrow(new PaymentGatewayException("Failed to create a payment at the payment provider"));

        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    private String bearer() {
        Users user = Users.register(EMAIL, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        return "Bearer " + jwtService.generateToken(EMAIL);
    }

    private String validRequest() {
        return """
                {
                  "delivery": {
                    "recipientName": "Ivan Petrov",
                    "recipientPhone": "+79991234567",
                    "provider": "CDEK",
                    "method": "COURIER",
                    "country": "Russia",
                    "region": "Moscow",
                    "city": "Moscow",
                    "postalCode": "101000",
                    "street": "Tverskaya",
                    "house": "1",
                    "apartment": "10"
                  }
                }
                """;
    }

    private CheckoutResponse checkoutResponse() {
        LocalDateTime now = LocalDateTime.now();
        OrderResponse order = new OrderResponse(
                10L,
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
        PaymentResponse payment = new PaymentResponse(
                20L,
                10L,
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
        return new CheckoutResponse(order, payment);
    }
}
