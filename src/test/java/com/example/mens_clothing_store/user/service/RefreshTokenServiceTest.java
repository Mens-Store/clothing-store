package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.common.exception.InvalidRefreshTokenException;
import com.example.mens_clothing_store.common.security.RefreshTokenGenerator;
import com.example.mens_clothing_store.common.security.RefreshTokenProperties;
import com.example.mens_clothing_store.user.model.RefreshToken;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.RefreshTokenRepository;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.repository.Lock;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Duration EXPIRATION = Duration.ofDays(30);
    private static final Duration GRACE = Duration.ofSeconds(5);

    @Mock
    private RefreshTokenRepository repository;

    private final RefreshTokenGenerator generator = new RefreshTokenGenerator();

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(
                repository,
                generator,
                new RefreshTokenProperties(EXPIRATION, GRACE)
        );
    }

    @Test
    void issuedTokenIsStoredOnlyAsHash() {
        Users user = user();

        String rawToken = service.issue(user);

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(saved.capture());

        RefreshToken token = saved.getValue();

        assertThat(rawToken).hasSize(RefreshTokenGenerator.RAW_TOKEN_LENGTH);
        assertThat(token.getTokenHash())
                .hasSize(64)
                .isEqualTo(generator.hash(rawToken))
                .isNotEqualTo(rawToken);
        assertThat(token.getFamilyId()).isNotNull();
        assertThat(token.getUser()).isSameAs(user);
        assertThat(token.getRevokedAt()).isNull();
        assertThat(token.getExpiresAt()).isEqualTo(token.getIssuedAt().plus(EXPIRATION));
    }

    @Test
    void rotationRevokesOldTokenAndCreatesReplacementInSameFamily() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        RefreshTokenService.RotationResult result = service.rotate(rawToken);

        assertThat(result.user()).isSameAs(user);
        assertThat(result.refreshToken())
                .hasSize(RefreshTokenGenerator.RAW_TOKEN_LENGTH)
                .isNotEqualTo(rawToken);
        assertThat(current.isRevoked()).isTrue();
        assertThat(current.getRevokedAt()).isNotNull();
        assertThat(current.getReplacedBy()).isNotNull();
        assertThat(current.getReplacedBy().getFamilyId()).isEqualTo(current.getFamilyId());

        verify(repository).save(argThat(replacement ->
                replacement != current
                        && replacement.getFamilyId().equals(current.getFamilyId())
                        && replacement.getTokenHash().equals(generator.hash(result.refreshToken()))
        ));
    }

    @Test
    void unknownTokenIsRejectedWithoutTouchingTheFamily() {
        String rawToken = generator.generate();
        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository, never()).revokeFamily(any(), any());
        verify(repository, never()).save(any());
    }

    @Test
    void malformedTokenIsRejectedBeforeAnyDatabaseLookup() {
        assertThatThrownBy(() -> service.rotate("not-a-valid-refresh-token"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void expiredTokenIsRejectedWithoutTouchingTheFamily() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken expired = token(
                user,
                UUID.randomUUID(),
                generator.hash(rawToken),
                now.minusDays(2),
                now.minusDays(1)
        );

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository, never()).revokeFamily(any(), any());
        verify(repository, never()).save(any());
    }

    @Test
    void reuseOfRotatedTokenOutsideGracePeriodRevokesWholeFamily() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        current.revoke(now.minusMinutes(1));
        current.markReplacedBy(token(user, current.getFamilyId(), generator.hash(generator.generate()), now, now.plus(EXPIRATION)));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository).revokeFamily(eq(current.getFamilyId()), any(LocalDateTime.class));
        verify(repository, never()).save(any());
    }

    @Test
    void reuseWithinGracePeriodDoesNotRevokeFamily() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        current.revoke(now.minusSeconds(1));
        current.markReplacedBy(token(user, current.getFamilyId(), generator.hash(generator.generate()), now, now.plus(EXPIRATION)));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository, never()).revokeFamily(any(), any());
        verify(repository, never()).save(any());
    }

    @Test
    void revokedTokenWithoutReplacementRevokesFamily() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        current.revoke(now.minusMinutes(1));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository).revokeFamily(eq(current.getFamilyId()), any(LocalDateTime.class));
    }

    @Test
    void disabledUserCannotRotateAndFamilyIsRevoked() {
        Users user = user();
        user.disable();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository).revokeFamily(eq(current.getFamilyId()), any(LocalDateTime.class));
        verify(repository, never()).save(any());
    }

    @Test
    void logoutRevokesFamilyOfTheCurrentToken() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        service.revoke(rawToken);

        verify(repository).revokeFamily(eq(current.getFamilyId()), any(LocalDateTime.class));
    }

    @Test
    void logoutWithUnknownTokenIsSilent() {
        String rawToken = generator.generate();
        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.empty());

        service.revoke(rawToken);

        verify(repository, never()).revokeFamily(any(), any());
    }

    @Test
    void logoutIgnoresMalformedToken() {
        service.revoke("not-a-valid-refresh-token");

        verifyNoInteractions(repository);
    }

    /**
     * Simulates two parallel refresh requests with the same token after the row lock is released:
     * the first one rotates, the second one sees the revoked token. Because the reuse happens
     * within the grace window, the family must survive.
     */
    @Test
    void secondConcurrentRefreshDoesNotRevokeTheSession() {
        Users user = user();
        String rawToken = generator.generate();
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = token(user, UUID.randomUUID(), generator.hash(rawToken), now, now.plus(EXPIRATION));

        when(repository.findByTokenHashForUpdate(generator.hash(rawToken))).thenReturn(Optional.of(current));

        service.rotate(rawToken);

        assertThatThrownBy(() -> service.rotate(rawToken))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository, never()).revokeFamily(any(), any());
    }

    @Test
    void rotateLookupUsesPessimisticWriteLock() throws NoSuchMethodException {
        Method lookup = RefreshTokenRepository.class.getMethod("findByTokenHashForUpdate", String.class);
        Lock lock = lookup.getAnnotation(Lock.class);

        assertThat(lock).isNotNull();
        assertThat(lock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void missingOrNonPositiveExpirationFailsStartup() {
        assertThatThrownBy(() -> new RefreshTokenService(
                repository,
                generator,
                new RefreshTokenProperties(null, GRACE)
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("security.refresh-token.expiration");

        assertThatThrownBy(() -> new RefreshTokenService(
                repository,
                generator,
                new RefreshTokenProperties(Duration.ZERO, GRACE)
        ))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void negativeGracePeriodFailsStartup() {
        assertThatThrownBy(() -> new RefreshTokenService(
                repository,
                generator,
                new RefreshTokenProperties(EXPIRATION, Duration.ofSeconds(-1))
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rotation-grace-period");
    }

    private static Users user() {
        return Users.register("user@example.com", "+79990000000", "encoded-password");
    }

    private static RefreshToken token(
            Users user,
            UUID familyId,
            String tokenHash,
            LocalDateTime issuedAt,
            LocalDateTime expiresAt
    ) {
        return RefreshToken.issue(user, familyId, tokenHash, issuedAt, expiresAt);
    }
}
