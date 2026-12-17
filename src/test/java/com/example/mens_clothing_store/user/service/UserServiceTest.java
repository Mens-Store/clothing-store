package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.cart.service.CartService;
import com.example.mens_clothing_store.common.exception.CartCreationException;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.user.dto.request.UserRegistrationRequest;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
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
                authenticationManager,
                jwtService,
                passwordEncoder,
                refreshTokenService,
                cartService
        );
    }

    @Test
    void registrationCreatesUserThenCartThenTokens() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
        when(userRepository.save(any(Users.class))).thenAnswer(invocation -> {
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

        InOrder order = inOrder(userRepository, cartService, refreshTokenService);
        order.verify(userRepository).save(any(Users.class));
        order.verify(cartService).createForUser(any(Users.class));
        order.verify(refreshTokenService).issue(any(Users.class));
    }

    @Test
    void registrationRollsBackWhenCartCreationFails() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
        when(userRepository.save(any(Users.class)))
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
        verify(userRepository).save(any(Users.class));
        verify(refreshTokenService, never()).issue(any(Users.class));
    }

    @Test
    void existingEmailDoesNotCreateCart() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> service.register(request()))
                .isInstanceOf(com.example.mens_clothing_store.common.exception.EmailAlreadyExistsException.class);

        verify(cartService, never()).createForUser(any(Users.class));
        verify(userRepository, never()).save(any(Users.class));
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
