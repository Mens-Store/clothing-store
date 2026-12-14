package com.example.mens_clothing_store.common.config;

import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = JwtFilterTest.ProbeController.class)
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
        JwtFilterTest.ProbeController.class
})
class JwtFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void validTokenOfEnabledAdminIsAccepted() throws Exception {
        String email = "admin@example.com";
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(userWithRole(email, UserRole.ADMIN)));

        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(jwtService.generateToken(email))))
                .andExpect(status().isOk());
    }

    @Test
    void requestWithoutTokenIsRejectedWithJsonBody() throws Exception {
        mockMvc.perform(get("/api/admin/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/admin/probe"));
    }

    @Test
    void malformedTokenIsRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer("not-a-jwt")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void expiredTokenIsRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(expiredToken("admin@example.com"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejectedWithUnauthorized() throws Exception {
        String email = "admin@example.com";
        String foreignToken = forEmail(JwtTestSecrets.OTHER_SECRET, email);

        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(foreignToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenOfDeletedUserIsRejectedWithUnauthorized() throws Exception {
        String email = "deleted@example.com";
        when(userRepository.findByEmail(email)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(jwtService.generateToken(email))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenOfDisabledUserIsRejectedWithUnauthorized() throws Exception {
        String email = "disabled@example.com";
        Users disabledUser = userWithRole(email, UserRole.ADMIN);
        disabledUser.disable();
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(disabledUser));

        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", bearer(jwtService.generateToken(email))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenIsRejectedEvenOnPublicEndpoint() throws Exception {
        mockMvc.perform(get("/api/catalog/probe")
                        .header("Authorization", bearer("broken-token")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void nonBearerAuthorizationHeaderIsIgnored() throws Exception {
        mockMvc.perform(get("/api/catalog/probe")
                        .header("Authorization", "Basic dXNlcjpwYXNzd29yZA=="))
                .andExpect(status().isOk());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String expiredToken(String email) {
        Instant issuedAt = Instant.now().minusSeconds(3600);

        return Jwts.builder()
                .subject(email)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(JwtTestSecrets.SECRET)))
                .compact();
    }

    private static String forEmail(String secret, String email) {
        return Jwts.builder()
                .subject(email)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)))
                .compact();
    }

    private static Users userWithRole(String email, UserRole role) {
        Users user = Users.register(email.toLowerCase(Locale.ROOT), "+79990000000", "encoded-password");
        user.changeRole(role);
        return user;
    }

    @RestController
    static class ProbeController {

        @GetMapping("/api/admin/probe")
        String adminProbe() {
            return "admin-ok";
        }

        @GetMapping("/api/catalog/probe")
        String catalogProbe() {
            return "catalog-ok";
        }
    }
}
