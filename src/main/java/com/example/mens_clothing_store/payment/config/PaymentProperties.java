package com.example.mens_clothing_store.payment.config;

import com.example.mens_clothing_store.payment.model.PaymentProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
        PaymentProvider provider,
        String currency,
        Duration paymentTtl,
        Long expirationCheckMs
) {

    public PaymentProperties {
        if (provider == null) {
            provider = PaymentProvider.FAKE;
        }

        if (currency == null || currency.isBlank()) {
            currency = "RUB";
        }

        if (paymentTtl == null || paymentTtl.isZero() || paymentTtl.isNegative()) {
            paymentTtl = Duration.ofMinutes(30);
        }

        if (expirationCheckMs == null || expirationCheckMs <= 0) {
            expirationCheckMs = 60_000L;
        }
    }
}
