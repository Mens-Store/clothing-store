package com.example.mens_clothing_store.common.cache;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.cache")
public class CacheProperties {

    private Duration categoriesTtl = Duration.ofHours(1);
    private Duration catalogTtl = Duration.ofMinutes(5);
}
