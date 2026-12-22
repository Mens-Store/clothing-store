package com.example.mens_clothing_store.common.cache;

import com.example.mens_clothing_store.catalog.cache.CatalogPage;
import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Configuration
@EnableCaching
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfiguration implements CachingConfigurer {

    @Bean
    public RedisCacheManager cacheManager(
            RedisConnectionFactory connectionFactory,
            JsonMapper jsonMapper,
            CacheProperties properties
    ) {
        RedisSerializationContext.SerializationPair<String> keyPair =
                RedisSerializationContext.SerializationPair.fromSerializer(
                        new StringRedisSerializer(StandardCharsets.UTF_8)
                );

        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .serializeKeysWith(keyPair)
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(jsonMapper, Object.class)
                ))
                .disableCachingNullValues();

        RedisCacheConfiguration categories = defaults
                .entryTtl(properties.getCategoriesTtl())
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(
                                jsonMapper,
                                jsonMapper.getTypeFactory().constructCollectionType(
                                        List.class,
                                        CategoryResponse.class
                                )
                        )
                ));

        RedisCacheConfiguration catalogProducts = defaults
                .entryTtl(properties.getCatalogTtl())
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(jsonMapper, CatalogPage.class)
                ));

        Map<String, RedisCacheConfiguration> initialConfigurations = Map.of(
                CacheNames.CATEGORIES, categories,
                CacheNames.CATALOG_PRODUCTS, catalogProducts
        );

        RedisCacheWriter cacheWriter = RedisCacheWriter.create(
                connectionFactory,
                configurer -> configurer.immediateWrites()
        );

        return RedisCacheManager.builder(cacheWriter)
                .cacheDefaults(defaults)
                .initialCacheNames(initialConfigurations.keySet())
                .withInitialCacheConfigurations(initialConfigurations)
                .disableCreateOnMissingCache()
                .build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
