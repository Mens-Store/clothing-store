package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.cart.service.CartService;
import com.example.mens_clothing_store.common.exception.CartCreationException;
import com.example.mens_clothing_store.common.exception.EmailAlreadyExistsException;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.user.dto.request.UserRegistrationRequest;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.model.UserProfile;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserProfileRepository;
import com.example.mens_clothing_store.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String EMAIL = "new@example.com";
    private static final String PASSWORD = "password123";

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private CartService cartService;

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(
                userRepository,
                userProfileRepository,
                authenticationManager,
                jwtService,
                passwordEncoder,
                refreshTokenService,
                cartService
        );
    }

    @Test
    void registrationCreatesUserThenProfileThenCartThenTokens() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
        when(userRepository.saveAndFlush(any(Users.class))).thenAnswer(invocation -> {
            Users saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 1L);
            return saved;
        });
        when(jwtService.generateToken(EMAIL)).thenReturn("access-token");
        when(refreshTokenService.issue(any(Users.class))).thenReturn("refresh-token");

        AuthResponse response = service.register(request());

        assertThat(response.user().email()).isEqualTo(EMAIL);
        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isEqualTo("refresh-token");

        ArgumentCaptor<UserProfile> profileCaptor = ArgumentCaptor.forClass(UserProfile.class);

        InOrder order = inOrder(
                userRepository,
                userProfileRepository,
                cartService,
                refreshTokenService
        );
        order.verify(userRepository).saveAndFlush(any(Users.class));
        order.verify(userProfileRepository).save(profileCaptor.capture());
        order.verify(cartService).createForUser(any(Users.class));
        order.verify(refreshTokenService).issue(any(Users.class));

        UserProfile savedProfile = profileCaptor.getValue();
        assertThat(savedProfile.getUser().getEmail()).isEqualTo(EMAIL);
        assertThat(savedProfile.getFirstName()).isEqualTo("John");
        assertThat(savedProfile.getLastName()).isEqualTo("Doe");
    }

    @Test
    void registrationRollsBackWhenCartCreationFails() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new CartCreationException("Could not create cart"))
                .when(cartService).createForUser(any(Users.class));

        PlatformTransactionManager transactionManager =
                mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());

        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(
                new AnnotationTransactionAttributeSource()
        );

        ProxyFactory proxyFactory = new ProxyFactory(service);
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice(interceptor);

        UserService transactionalService =
                (UserService) proxyFactory.getProxy();

        assertThatThrownBy(() -> transactionalService.register(request()))
                .isInstanceOf(CartCreationException.class);

        verify(transactionManager).rollback(any(TransactionStatus.class));
        verify(transactionManager, never()).commit(any());
        verify(userRepository).saveAndFlush(any(Users.class));
        verify(refreshTokenService, never()).issue(any(Users.class));
    }

    @Test
    void existingEmailDoesNotCreateCart() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> service.register(request()))
                .isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessage("Email already exists");

        verify(userProfileRepository, never()).save(any(UserProfile.class));
        verify(cartService, never()).createForUser(any(Users.class));
        verify(userRepository, never()).saveAndFlush(any(Users.class));
    }

    @Test
    void concurrentDuplicateEmailIsMappedToConflict() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "could not execute statement; ERROR: duplicate key value violates unique constraint \"uk_users_email\""
                ));

        assertThatThrownBy(() -> service.register(request()))
                .isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessage("Email already exists");

        verify(userProfileRepository, never()).save(any(UserProfile.class));
        verify(cartService, never()).createForUser(any(Users.class));
    }

    @Test
    void loginNormalizesEmailBeforeAuthentication() {
        Users user = Users.register(EMAIL, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", 1L);

        when(authenticationManager.authenticate(any()))
                .thenReturn(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        EMAIL,
                        null,
                        java.util.List.of()
                ));
        when(userRepository.findByEmail(EMAIL)).thenReturn(java.util.Optional.of(user));
        when(jwtService.generateToken(EMAIL)).thenReturn("access-token");
        when(refreshTokenService.issue(user)).thenReturn("refresh-token");

        AuthResponse response = service.login(
                new com.example.mens_clothing_store.user.dto.request.UserLoginRequest(
                        "  " + EMAIL.toUpperCase(java.util.Locale.ROOT) + "  ",
                        PASSWORD
                )
        );

        ArgumentCaptor<org.springframework.security.core.Authentication> captor =
                ArgumentCaptor.forClass(org.springframework.security.core.Authentication.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo(EMAIL);
        assertThat(response.user().email()).isEqualTo(EMAIL);
        verify(userRepository).findByEmail(EMAIL);
    }

    @Test
    void unrelatedDataIntegrityViolationIsNotSwallowed() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userRepository.saveAndFlush(any(Users.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "could not execute statement; ERROR: null value in column \"phone_number\""
                ));

        assertThatThrownBy(() -> service.register(request()))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(userProfileRepository, never()).save(any(UserProfile.class));
        verify(cartService, never()).createForUser(any(Users.class));
    }

    private static UserRegistrationRequest request() {
        return new UserRegistrationRequest(
                " " + EMAIL + " ",
                PASSWORD,
                "John",
                "Doe",
                "+79990000000"
        );
    }
}
