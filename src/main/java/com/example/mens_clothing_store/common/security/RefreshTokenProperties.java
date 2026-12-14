package com.example.mens_clothing_store.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "security.refresh-token")
public record RefreshTokenProperties(
        Duration expiration,
        Duration rotationGracePeriod
) {
}
