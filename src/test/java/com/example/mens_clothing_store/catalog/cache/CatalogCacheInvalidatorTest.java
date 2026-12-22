package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.common.cache.CacheNames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogCacheInvalidatorTest {

    @Mock
    private CacheManager cacheManager;

    @Mock
    private Cache catalogCache;

    @Mock
    private Cache categoriesCache;

    private CatalogCacheInvalidator invalidator;

    @BeforeEach
    void setUp() {
        invalidator = new CatalogCacheInvalidator(cacheManager);
    }

    @Test
    void evictCatalogClearsCatalogCache() {
        when(cacheManager.getCache(CacheNames.CATALOG_PRODUCTS))
                .thenReturn(catalogCache);

        invalidator.evictCatalog();

        verify(catalogCache).clear();
    }

    @Test
    void evictCategoriesClearsCategoriesCache() {
        when(cacheManager.getCache(CacheNames.CATEGORIES))
                .thenReturn(categoriesCache);

        invalidator.evictCategories();

        verify(categoriesCache).clear();
    }

    @Test
    void evictDoesNothingWhenCacheIsMissing() {
        when(cacheManager.getCache(CacheNames.CATALOG_PRODUCTS)).thenReturn(null);

        assertThatCode(invalidator::evictCatalog).doesNotThrowAnyException();
    }

    @Test
    void evictDoesNotPropagateRedisFailure() {
        Cache failingCache = mock(Cache.class);
        when(cacheManager.getCache(CacheNames.CATALOG_PRODUCTS))
                .thenReturn(failingCache);
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(failingCache).clear();

        assertThatCode(invalidator::evictCatalog).doesNotThrowAnyException();
    }
}
