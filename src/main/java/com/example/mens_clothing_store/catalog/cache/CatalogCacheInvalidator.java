package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.common.cache.CacheNames;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogCacheInvalidator {

    private final CacheManager cacheManager;

    public void evictCatalog() {
        clear(CacheNames.CATALOG_PRODUCTS);
    }

    public void evictCategories() {
        clear(CacheNames.CATEGORIES);
    }

    private void clear(String cacheName) {
        try {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
                log.debug("Cleared cache '{}'", cacheName);
            }
        } catch (RuntimeException exception) {
            log.warn("Failed to clear cache '{}': {}", cacheName, exception.getMessage());
        }
    }
}
