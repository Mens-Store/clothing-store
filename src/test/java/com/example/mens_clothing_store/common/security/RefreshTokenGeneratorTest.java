package com.example.mens_clothing_store.common.security;

import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenGeneratorTest {

    private final RefreshTokenGenerator generator = new RefreshTokenGenerator();

    @Test
    void generatedTokenHas256BitsOfEntropy() {
        String token = generator.generate();

        assertThat(token)
                .hasSize(RefreshTokenGenerator.RAW_TOKEN_LENGTH)
                .matches("^[A-Za-z0-9_-]{43}$");

        assertThat(Base64.getUrlDecoder().decode(token))
                .hasSize(RefreshTokenGenerator.TOKEN_BYTES);
    }

    @Test
    void generatedTokensAreUnique() {
        Set<String> tokens = IntStream.range(0, 100)
                .mapToObj(ignored -> generator.generate())
                .collect(Collectors.toSet());

        assertThat(tokens).hasSize(100);
    }

    @Test
    void hashIsStableSha256Hex() {
        String token = generator.generate();

        assertThat(generator.hash(token))
                .hasSize(64)
                .matches("^[0-9a-f]{64}$")
                .isEqualTo(generator.hash(token));
    }

    @Test
    void differentTokensProduceDifferentHashes() {
        String first = generator.generate();
        String second = generator.generate();

        assertThat(generator.hash(first)).isNotEqualTo(generator.hash(second));
    }

    @Test
    void hashDoesNotContainTheRawToken() {
        String token = generator.generate();

        assertThat(generator.hash(token)).doesNotContain(token);
    }
}
