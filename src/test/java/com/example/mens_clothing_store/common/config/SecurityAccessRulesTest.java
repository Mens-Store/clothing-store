package com.example.mens_clothing_store.common.config;

import com.example.mens_clothing_store.analytics.controller.ProductAnalyticsController;
import com.example.mens_clothing_store.analytics.dto.TopProductsPageResponse;
import com.example.mens_clothing_store.analytics.service.ProductAnalyticsService;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.user.controller.UserController;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.dto.response.TokenResponse;
import com.example.mens_clothing_store.user.dto.response.UserResponse;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import com.example.mens_clothing_store.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ProductAnalyticsController.class, UserController.class})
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
        ApiErrorResponseWriter.class,
        SecurityAccessRulesTest.ProbeController.class
})
class SecurityAccessRulesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private ProductAnalyticsService productAnalyticsService;

    @MockitoBean
    private UserService userService;

    @Test
    void anonymousGets401OnAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/probe"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerGets403OnAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void urlLevel403IsReturnedAsStructuredJson() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.path").value("/api/admin/probe"));
    }

    @Test
    void methodLevel403UsesTheSameStructuredJson() throws Exception {
        mockMvc.perform(get("/api/catalog/admin-only")
                        .header("Authorization", bearer(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.path").value("/api/catalog/admin-only"));
    }

    @Test
    void managerGets200OnCatalogAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/products/probe")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isOk());
    }

    @Test
    void managerGets200OnInventoryAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/inventory/probe")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isOk());
    }

    @Test
    void managerGets403OnAdminOnlyEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGets200OnAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(UserRole.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void managerGets403OnFinancialAnalytics() throws Exception {
        mockMvc.perform(get("/api/admin/analytics/financial")
                        .param("type", "REVENUE")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGets200OnFinancialAnalytics() throws Exception {
        when(productAnalyticsService.getFinancialMetric(any(), any(), any()))
                .thenReturn(new BigDecimal("100.00"));

        mockMvc.perform(get("/api/admin/analytics/financial")
                        .param("type", "GROSS_PROFIT")
                        .header("Authorization", bearer(UserRole.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void managerCanReadSalesTopProducts() throws Exception {
        stubTopProducts();

        mockMvc.perform(get("/api/admin/analytics/top-products")
                        .param("type", "SALES")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isOk());
    }

    @Test
    void managerCannotReadProfitTopProducts() throws Exception {
        stubTopProducts();

        mockMvc.perform(get("/api/admin/analytics/top-products")
                        .param("type", "PROFIT")
                        .header("Authorization", bearer(UserRole.MANAGER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadProfitTopProducts() throws Exception {
        stubTopProducts();

        mockMvc.perform(get("/api/admin/analytics/top-products")
                        .param("type", "PROFIT")
                        .header("Authorization", bearer(UserRole.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void publicCatalogIsAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/catalog/probe"))
                .andExpect(status().isOk());
    }

    @Test
    void productImagesAreAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/uploads/probe"))
                .andExpect(status().isOk());
    }

    @Test
    void registrationIsPublic() throws Exception {
        when(userService.register(any())).thenReturn(new AuthResponse(
                new UserResponse(1L, "new@example.com", UserRole.CUSTOMER, "+79990000000", null),
                "token",
                "refresh-token"
        ));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "new@example.com",
                                  "password": "password123",
                                  "firstName": "John",
                                  "lastName": "Doe",
                                  "phone": "+79990000000"
                                }
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void refreshEndpointIsPublic() throws Exception {
        when(userService.refresh(any())).thenReturn(new TokenResponse("access-token", "refresh-token"));

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"refresh-token\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void logoutEndpointIsPublic() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"refresh-token\"}"))
                .andExpect(status().isNoContent());

        verify(userService).logout(any());
    }

    @Test
    void unknownRouteIsDeniedForAuthenticatedCustomer() throws Exception {
        mockMvc.perform(get("/api/unknown")
                        .header("Authorization", bearer(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden());
    }

    private void stubTopProducts() {
        when(productAnalyticsService.getTopProducts(any(), anyInt(), anyInt(), any(), any()))
                .thenReturn(new TopProductsPageResponse(
                        List.of(), 0, 3, 0, 0, BigDecimal.ZERO
                ));
    }

    private String bearer(UserRole role) {
        String email = role.name().toLowerCase(Locale.ROOT) + "@example.com";

        when(userRepository.findByEmail(email))
                .thenReturn(Optional.of(userWithRole(email, role)));

        return "Bearer " + jwtService.generateToken(email);
    }

    private static Users userWithRole(String email, UserRole role) {
        Users user = Users.register(email, "+79990000000", "encoded-password");
        user.changeRole(role);
        return user;
    }

    @RestController
    static class ProbeController {

        @GetMapping("/api/admin/probe")
        String adminProbe() {
            return "admin-ok";
        }

        @GetMapping("/api/admin/products/probe")
        String productsProbe() {
            return "products-ok";
        }

        @GetMapping("/api/admin/inventory/probe")
        String inventoryProbe() {
            return "inventory-ok";
        }

        @GetMapping("/api/catalog/probe")
        String catalogProbe() {
            return "catalog-ok";
        }

        @PreAuthorize("hasRole('ADMIN')")
        @GetMapping("/api/catalog/admin-only")
        String catalogAdminOnly() {
            return "catalog-admin-ok";
        }

        @GetMapping("/uploads/probe")
        String uploadsProbe() {
            return "uploads-ok";
        }
    }
}
