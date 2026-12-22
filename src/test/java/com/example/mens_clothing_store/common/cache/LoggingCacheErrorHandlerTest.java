package com.example.mens_clothing_store.common.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoggingCacheErrorHandlerTest {

    @Mock
    private Cache cache;

    @Test
    void cacheFailuresAreSwallowedAndLogged() {
        when(cache.getName()).thenReturn(CacheNames.CATALOG_PRODUCTS);
        LoggingCacheErrorHandler handler = new LoggingCacheErrorHandler();
        RuntimeException failure = new IllegalStateException("Redis unavailable");

        assertThatCode(() -> {
            handler.handleCacheGetError(failure, cache, "key");
            handler.handleCachePutError(failure, cache, "key", "value");
            handler.handleCacheEvictError(failure, cache, "key");
            handler.handleCacheClearError(failure, cache);
        }).doesNotThrowAnyException();
    }
}
