package com.example.mens_clothing_store.user.controller;

import com.example.mens_clothing_store.cart.service.CartService;
import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.config.SecurityConfiguration;
import com.example.mens_clothing_store.common.exception.CartCreationException;
import com.example.mens_clothing_store.common.exception.InvalidRefreshTokenException;
import com.example.mens_clothing_store.common.security.ApiErrorResponseWriter;
import com.example.mens_clothing_store.common.security.JwtConfiguration;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.common.security.JwtTestSecrets;
import com.example.mens_clothing_store.common.security.RestAccessDeniedHandler;
import com.example.mens_clothing_store.common.security.RestAuthenticationEntryPoint;
import com.example.mens_clothing_store.user.model.UserProfile;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserProfileRepository;
import com.example.mens_clothing_store.user.repository.UserRepository;
import com.example.mens_clothing_store.user.service.MyUserDetailsService;
import com.example.mens_clothing_store.user.service.RefreshTokenService;
import com.example.mens_clothing_store.user.service.RefreshTokenService.RotationResult;
import com.example.mens_clothing_store.user.service.UserService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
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
        UserService.class
})
class AuthEndpointTest {

    private static final String EMAIL = "customer@example.com";
    private static final String PASSWORD = "password123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private UserProfileRepository userProfileRepository;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @MockitoBean
    private CartService cartService;

    @Test
    void validCredentialsReturnTokenPairForRegisteredUser() throws Exception {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user()));
        when(refreshTokenService.issue(any(Users.class))).thenReturn("refresh-token-value");

        MvcResult result = mockMvc.perform(loginRequest(PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").value("refresh-token-value"))
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andReturn();

        String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        assertThat(jwtService.parseToken(accessToken).getSubject()).isEqualTo(EMAIL);
    }

    @Test
    void wrongPasswordReturnsUnauthorized() throws Exception {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user()));

        mockMvc.perform(loginRequest("wrong-password"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(jsonPath("$.path").value("/api/auth/login"));
    }

    @Test
    void unknownEmailReturnsSameUnauthorizedResponse() throws Exception {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        mockMvc.perform(loginRequest(PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void disabledUserCannotLogIn() throws Exception {
        Users disabledUser = user();
        disabledUser.disable();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(disabledUser));

        mockMvc.perform(loginRequest(PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void authenticationInfrastructureFailureReturnsInternalServerError() throws Exception {
        when(userRepository.findByEmail(anyString()))
                .thenThrow(new DataAccessResourceFailureException("database is unavailable"));

        mockMvc.perform(loginRequest(PASSWORD))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }

    @Test
    void registrationCreatesProfileAndReturnsCreated() throws Exception {
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(refreshTokenService.issue(any(Users.class)))
                .thenReturn("refresh-token-value");

        mockMvc.perform(registerRequest())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value("new@example.com"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").value("refresh-token-value"));

        ArgumentCaptor<UserProfile> profileCaptor =
                ArgumentCaptor.forClass(UserProfile.class);

        verify(userProfileRepository).save(profileCaptor.capture());
        verify(cartService).createForUser(any(Users.class));

        UserProfile profile = profileCaptor.getValue();
        assertThat(profile.getUser().getEmail()).isEqualTo("new@example.com");
        assertThat(profile.getFirstName()).isEqualTo("John");
        assertThat(profile.getLastName()).isEqualTo("Doe");
    }

    @Test
    void registrationWithExistingEmailReturnsStructuredConflict() throws Exception {
        when(userRepository.existsByEmail("new@example.com")).thenReturn(true);

        mockMvc.perform(registerRequest())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Email already exists"))
                .andExpect(jsonPath("$.path").value("/api/auth/register"));

        verifyNoInteractions(userProfileRepository, cartService);
    }

    @Test
    void registrationRaceOnUniqueEmailReturnsStructuredConflict() throws Exception {
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "could not execute statement; ERROR: duplicate key value violates unique constraint \"uk_users_email\""
                ));

        mockMvc.perform(registerRequest())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Email already exists"))
                .andExpect(jsonPath("$.path").value("/api/auth/register"));

        verifyNoInteractions(userProfileRepository, cartService);
    }

    @Test
    void registrationReturnsInternalServerErrorWhenCartCreationFails() throws Exception {
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new CartCreationException("Could not create cart"))
                .when(cartService).createForUser(any(Users.class));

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
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Could not create cart"))
                .andExpect(jsonPath("$.path").value("/api/auth/register"));
    }

    @Test
    void refreshRotatesTokenPair() throws Exception {
        when(refreshTokenService.rotate("valid-refresh-token"))
                .thenReturn(new RotationResult(user(), "new-refresh-token"));

        MvcResult result = mockMvc.perform(refreshRequest("/api/auth/refresh", "valid-refresh-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").value("new-refresh-token"))
                .andReturn();

        String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        assertThat(jwtService.parseToken(accessToken).getSubject()).isEqualTo(EMAIL);
    }

    @Test
    void refreshWithInvalidTokenReturnsStructuredUnauthorized() throws Exception {
        when(refreshTokenService.rotate("invalid-refresh-token"))
                .thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(refreshRequest("/api/auth/refresh", "invalid-refresh-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Refresh token is invalid or expired"))
                .andExpect(jsonPath("$.path").value("/api/auth/refresh"));
    }

    @Test
    void logoutRevokesTokenAndReturnsNoContent() throws Exception {
        mockMvc.perform(refreshRequest("/api/auth/logout", "valid-refresh-token"))
                .andExpect(status().isNoContent());

        verify(refreshTokenService).revoke("valid-refresh-token");
    }

    @Test
    void refreshTokenIsNotAcceptedAsAccessToken() throws Exception {
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", "Bearer " + "a".repeat(43)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    private Users user() {
        Users user = Users.register(EMAIL, "+79990000000", passwordEncoder.encode(PASSWORD));
        user.changeRole(UserRole.CUSTOMER);
        return user;
    }

    private static MockHttpServletRequestBuilder registerRequest() {
        return post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "email": "new@example.com",
                          "password": "password123",
                          "firstName": "John",
                          "lastName": "Doe",
                          "phone": "+79990000000"
                        }
                        """);
    }

    private static MockHttpServletRequestBuilder loginRequest(String password) {
        return post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "email": "customer@example.com",
                          "password": "%s"
                        }
                        """.formatted(password));
    }

    private static MockHttpServletRequestBuilder refreshRequest(String path, String refreshToken) {
        return post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "refreshToken": "%s"
                        }
                        """.formatted(refreshToken));
    }
}
