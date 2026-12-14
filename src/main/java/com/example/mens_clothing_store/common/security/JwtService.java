package com.example.mens_clothing_store.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final Duration tokenTtl;

    public JwtService(JwtProperties properties) {
        this.signingKey = createSigningKey(properties.secret());
        this.tokenTtl = requirePositiveTtl(properties.expiration());
    }

    public String generateToken(String email) {
        Instant issuedAt = Instant.now();

        return Jwts.builder()
                .subject(email)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(tokenTtl)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Verifies the signature and the expiration date in a single parsing pass.
     * Tampered or expired tokens fail with {@link JwtException} subclasses
     * (for example {@code ExpiredJwtException}), so callers get a clear reason.
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isIssuedFor(Claims claims, UserDetails userDetails) {
        return userDetails.getUsername().equals(claims.getSubject());
    }

    private static SecretKey createSigningKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "security.jwt.secret is not configured; set the JWT_SECRET environment variable"
            );
        }

        try {
            return Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        } catch (JwtException ex) {
            throw new IllegalStateException(
                    "security.jwt.secret must be a Base64-encoded HMAC-SHA256 key of at least 256 bits",
                    ex
            );
        }
    }

    private static Duration requirePositiveTtl(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalStateException("security.jwt.expiration must be a positive duration");
        }

        return ttl;
    }
}
