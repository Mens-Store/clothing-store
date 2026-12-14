package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.common.exception.InvalidRefreshTokenException;
import com.example.mens_clothing_store.common.security.RefreshTokenGenerator;
import com.example.mens_clothing_store.common.security.RefreshTokenProperties;
import com.example.mens_clothing_store.user.model.RefreshToken;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Server-side lifecycle of refresh tokens: issue, rotation, revocation and reuse detection.
 * Contains no HTTP or DTO concerns, so the transport (JSON body or an HttpOnly cookie) can change
 * without touching this class.
 */
@Service
@Slf4j
public class RefreshTokenService {

    private static final Pattern RAW_TOKEN_PATTERN =
            Pattern.compile("^[A-Za-z0-9_-]{" + RefreshTokenGenerator.RAW_TOKEN_LENGTH + "}$");

    private final RefreshTokenRepository repository;
    private final RefreshTokenGenerator generator;
    private final Duration expiration;
    private final Duration rotationGracePeriod;

    public RefreshTokenService(
            RefreshTokenRepository repository,
            RefreshTokenGenerator generator,
            RefreshTokenProperties properties
    ) {
        this.repository = repository;
        this.generator = generator;
        this.expiration = requirePositive(properties.expiration(), "security.refresh-token.expiration");
        this.rotationGracePeriod = requireNonNegative(
                properties.rotationGracePeriod(),
                "security.refresh-token.rotation-grace-period"
        );
    }

    @Transactional
    public String issue(Users user) {
        LocalDateTime now = LocalDateTime.now();
        String rawToken = generator.generate();

        repository.save(RefreshToken.issue(
                user,
                UUID.randomUUID(),
                generator.hash(rawToken),
                now,
                now.plus(expiration)
        ));

        return rawToken;
    }

    /**
     * Rotates a refresh token: validates it, revokes the old row, creates the replacement in the
     * same family and returns the user plus the new raw token. The transaction deliberately
     * commits even when an {@link InvalidRefreshTokenException} is thrown, because reuse detection
     * revokes the whole family and that revocation must survive the rejected request.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RotationResult rotate(String rawToken) {
        LocalDateTime now = LocalDateTime.now();
        RefreshToken current = findByRawToken(rawToken);

        if (current.isRevoked()) {
            handleReuse(current, now);
        }

        if (current.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }

        Users user = current.getUser();

        if (!user.isEnabled()) {
            log.debug("Revoking token family of disabled user {}", user.getId());
            repository.revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }

        String newRawToken = generator.generate();

        RefreshToken replacement = RefreshToken.issue(
                user,
                current.getFamilyId(),
                generator.hash(newRawToken),
                now,
                now.plus(expiration)
        );

        repository.save(replacement);

        current.revoke(now);
        current.markReplacedBy(replacement);

        return new RotationResult(user, newRawToken);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || !RAW_TOKEN_PATTERN.matcher(rawToken).matches()) {
            return;
        }

        repository.findByTokenHashForUpdate(generator.hash(rawToken))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), LocalDateTime.now()));
    }

    private RefreshToken findByRawToken(String rawToken) {
        if (rawToken == null || !RAW_TOKEN_PATTERN.matcher(rawToken).matches()) {
            throw new InvalidRefreshTokenException();
        }

        return repository.findByTokenHashForUpdate(generator.hash(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);
    }

    private void handleReuse(RefreshToken token, LocalDateTime now) {
        boolean withinGracePeriod = token.getReplacedBy() != null
                && token.getRevokedAt().isAfter(now.minus(rotationGracePeriod));

        if (withinGracePeriod) {
            log.debug("Ignoring reuse of a recently rotated refresh token");
            throw new InvalidRefreshTokenException();
        }

        log.warn("Refresh token reuse detected; revoking token family {}", token.getFamilyId());
        repository.revokeFamily(token.getFamilyId(), now);
        throw new InvalidRefreshTokenException();
    }

    private static Duration requirePositive(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(property + " must be a positive duration");
        }

        return value;
    }

    private static Duration requireNonNegative(Duration value, String property) {
        if (value == null || value.isNegative()) {
            throw new IllegalStateException(property + " must not be negative");
        }

        return value;
    }

    public record RotationResult(Users user, String refreshToken) {
    }
}
