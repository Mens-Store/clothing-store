package com.example.mens_clothing_store.common.security;

import com.example.mens_clothing_store.user.model.UserPrincipal;
import com.example.mens_clothing_store.user.model.Users;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final Duration DEFAULT_TTL = Duration.ofHours(1);

    private final JwtService jwtService = jwtService(JwtTestSecrets.SECRET, DEFAULT_TTL);

    @Test
    void tokenIssuedBeforeRestartIsStillValidAfterRestart() {
        String token = jwtService.generateToken("user@example.com");

        JwtService afterRestart = jwtService(JwtTestSecrets.SECRET, DEFAULT_TTL);
        Claims claims = afterRestart.parseToken(token);

        assertThat(claims.getSubject()).isEqualTo("user@example.com");
        assertThat(afterRestart.isIssuedFor(claims, principal("user@example.com"))).isTrue();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = jwtService.generateToken("user@example.com");

        JwtService otherInstance = jwtService(JwtTestSecrets.OTHER_SECRET, DEFAULT_TTL);

        assertThatThrownBy(() -> otherInstance.parseToken(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenFailsWithExpiredJwtException() {
        Instant issuedAt = Instant.now().minusSeconds(3600);

        String expiredToken = Jwts.builder()
                .subject("user@example.com")
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(JwtTestSecrets.SECRET)))
                .compact();

        assertThatThrownBy(() -> jwtService.parseToken(expiredToken))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void configuredTtlIsUsedAsTokenExpiration() {
        Duration customTtl = Duration.ofMinutes(15);

        Claims claims = jwtService(JwtTestSecrets.SECRET, customTtl).parseToken(
                jwtService(JwtTestSecrets.SECRET, customTtl).generateToken("user@example.com")
        );

        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime())
                .isEqualTo(customTtl.toMillis());
    }

    @Test
    void tokenIssuedForAnotherUserIsNotValid() {
        Claims claims = jwtService.parseToken(jwtService.generateToken("user@example.com"));

        assertThat(jwtService.isIssuedFor(claims, principal("other@example.com"))).isFalse();
    }

    @Test
    void blankSecretFailsStartupWithActionableMessage() {
        assertThatThrownBy(() -> jwtService("   ", DEFAULT_TTL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        assertThatThrownBy(() -> jwtService(null, DEFAULT_TTL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void secretThatIsNotBase64FailsStartup() {
        assertThatThrownBy(() -> jwtService("not base64!!!", DEFAULT_TTL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("security.jwt.secret");
    }

    @Test
    void secretShorterThan256BitsFailsStartup() {
        String tooShort = Base64.getEncoder()
                .encodeToString("short-secret".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> jwtService(tooShort, DEFAULT_TTL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256 bits");
    }

    @Test
    void missingOrNonPositiveTtlFailsStartup() {
        assertThatThrownBy(() -> jwtService(JwtTestSecrets.SECRET, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("security.jwt.expiration");

        assertThatThrownBy(() -> jwtService(JwtTestSecrets.SECRET, Duration.ZERO))
                .isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> jwtService(JwtTestSecrets.SECRET, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalStateException.class);
    }

    private static JwtService jwtService(String secret, Duration ttl) {
        return new JwtService(new JwtProperties(secret, ttl));
    }

    private static UserPrincipal principal(String email) {
        return new UserPrincipal(Users.register(email, "+79990000000", "encoded-password"));
    }
}
