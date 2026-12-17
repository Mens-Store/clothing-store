package com.example.mens_clothing_store.cart.controller;

import com.example.mens_clothing_store.cart.dto.request.AddCartItemRequest;
import com.example.mens_clothing_store.cart.dto.request.UpdateCartItemRequest;
import com.example.mens_clothing_store.cart.dto.response.CartItemResponse;
import com.example.mens_clothing_store.cart.dto.response.CartResponse;
import com.example.mens_clothing_store.cart.service.CartService;
import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.CartItemNotFoundException;
import com.example.mens_clothing_store.common.exception.CartNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductVariantNotFound;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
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
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CartController.class)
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
class CartControllerTest {

    private static final long USER_ID = 1L;
    private static final String EMAIL = "customer@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private CartService cartService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void anonymousCannotAccessCart() throws Exception {
        mockMvc.perform(get("/api/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void getCartReturnsCurrentUsersCart() throws Exception {
        when(cartService.getCart(USER_ID)).thenReturn(cartResponse());

        mockMvc.perform(get("/api/cart")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.items[0].id").value(7))
                .andExpect(jsonPath("$.items[0].variantId").value(100))
                .andExpect(jsonPath("$.items[0].productName").value("Classic Shirt"))
                .andExpect(jsonPath("$.items[0].colorName").value("Black"))
                .andExpect(jsonPath("$.items[0].sizeName").value("M"))
                .andExpect(jsonPath("$.items[0].imageUrl").value("/uploads/products/shirt.jpg"))
                .andExpect(jsonPath("$.items[0].price").value(1000.0))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].totalPrice").value(2000.0))
                .andExpect(jsonPath("$.items[0].availableQuantity").value(10))
                .andExpect(jsonPath("$.items[0].available").value(true))
                .andExpect(jsonPath("$.totalQuantity").value(2))
                .andExpect(jsonPath("$.totalPrice").value(2000.0));

        verify(cartService).getCart(USER_ID);
    }

    @Test
    void getCartReturnsEmptyCart() throws Exception {
        when(cartService.getCart(USER_ID))
                .thenReturn(new CartResponse(10L, List.of(), 0, BigDecimal.ZERO));

        mockMvc.perform(get("/api/cart")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalQuantity").value(0))
                .andExpect(jsonPath("$.totalPrice").value(0));
    }

    @Test
    void getCartReturnsNotFoundWhenCartDoesNotExist() throws Exception {
        when(cartService.getCart(USER_ID))
                .thenThrow(new CartNotFoundException("Cart not found"));

        mockMvc.perform(get("/api/cart")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cart not found"))
                .andExpect(jsonPath("$.path").value("/api/cart"));
    }

    @Test
    void addItemReturnsCreatedItem() throws Exception {
        when(cartService.addItem(eq(USER_ID), any(AddCartItemRequest.class)))
                .thenReturn(itemResponse());

        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "variantId": 100,
                                  "quantity": 2
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.variantId").value(100))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalPrice").value(2000.0));

        verify(cartService).addItem(
                USER_ID,
                new AddCartItemRequest(100L, 2)
        );
    }

    @Test
    void addItemRejectsInvalidQuantityWithStructuredBadRequest() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "variantId": 100,
                                  "quantity": 21
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors.quantity").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/cart/items"));

        verifyNoInteractions(cartService);
    }

    @Test
    void addItemReturnsBadRequestForInactiveVariant() throws Exception {
        when(cartService.addItem(eq(USER_ID), any(AddCartItemRequest.class)))
                .thenThrow(new IllegalArgumentException("Variant is inactive"));

        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "variantId": 100,
                                  "quantity": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Variant is inactive"));
    }

    @Test
    void addItemReturnsNotFoundForUnknownVariant() throws Exception {
        when(cartService.addItem(eq(USER_ID), any(AddCartItemRequest.class)))
                .thenThrow(new ProductVariantNotFound("Variant not found"));

        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "variantId": 999,
                                  "quantity": 1
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Variant not found"));
    }

    @Test
    void updateItemReturnsUpdatedItem() throws Exception {
        when(cartService.updateItem(eq(USER_ID), eq(7L), any(UpdateCartItemRequest.class)))
                .thenReturn(itemResponse());

        mockMvc.perform(patch("/api/cart/items/7")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.quantity").value(2));

        verify(cartService).updateItem(
                USER_ID,
                7L,
                new UpdateCartItemRequest(2)
        );
    }

    @Test
    void updateItemRejectsInvalidQuantityWithStructuredBadRequest() throws Exception {
        mockMvc.perform(patch("/api/cart/items/7")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors.quantity").isNotEmpty());

        verifyNoInteractions(cartService);
    }

    @Test
    void updateItemReturnsNotFoundForForeignOrMissingItem() throws Exception {
        when(cartService.updateItem(eq(USER_ID), eq(999L), any(UpdateCartItemRequest.class)))
                .thenThrow(new CartItemNotFoundException("Cart item not found"));

        mockMvc.perform(patch("/api/cart/items/999")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 2
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cart item not found"));
    }

    @Test
    void deleteItemReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/cart/items/7")
                        .header("Authorization", bearer()))
                .andExpect(status().isNoContent());

        verify(cartService).removeItem(USER_ID, 7L);
    }

    @Test
    void deleteItemReturnsNotFoundForForeignOrMissingItem() throws Exception {
        org.mockito.Mockito.doThrow(new CartItemNotFoundException("Cart item not found"))
                .when(cartService).removeItem(USER_ID, 999L);

        mockMvc.perform(delete("/api/cart/items/999")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cart item not found"));
    }

    private String bearer() {
        Users user = Users.register(EMAIL, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        return "Bearer " + jwtService.generateToken(EMAIL);
    }

    private static CartItemResponse itemResponse() {
        return new CartItemResponse(
                7L,
                100L,
                "Classic Shirt",
                "Black",
                "M",
                "/uploads/products/shirt.jpg",
                new BigDecimal("1000.00"),
                2,
                new BigDecimal("2000.00"),
                10,
                true
        );
    }

    private static CartResponse cartResponse() {
        return new CartResponse(
                10L,
                List.of(itemResponse()),
                2,
                new BigDecimal("2000.00")
        );
    }
}
