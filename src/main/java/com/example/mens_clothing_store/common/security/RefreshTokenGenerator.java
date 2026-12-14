package com.example.mens_clothing_store.common.security;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Generates opaque refresh tokens and their storage hashes.
 *
 * <p>A token is 256 bits from {@link SecureRandom}, encoded as base64url without padding (43 chars).
 * Only the SHA-256 hash is persisted, so a database leak does not expose usable tokens.
 * A fast hash is intentional here: the input already has 256 bits of entropy and the hash is used
 * as an indexed lookup key. Password hashing algorithms with a per-row salt would make this lookup
 * impossible and add no security benefit for a random secret.
 */
@Component
public class RefreshTokenGenerator {

    public static final int TOKEN_BYTES = 32;
    public static final int RAW_TOKEN_LENGTH = 43;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    public String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    public String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
