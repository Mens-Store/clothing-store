package com.example.mens_clothing_store.catalog.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class CatalogCacheEventListenerTest {

    @Mock
    private CatalogCacheInvalidator cacheInvalidator;

    @Test
    void catalogChangedEvictsCatalogCache() {
        CatalogCacheEventListener listener =
                new CatalogCacheEventListener(cacheInvalidator);

        listener.onCatalogChanged(new CatalogChangedEvent());

        verify(cacheInvalidator).evictCatalog();
        verifyNoMoreInteractions(cacheInvalidator);
    }

    @Test
    void categoryChangedEvictsCategoriesAndCatalogCaches() {
        CatalogCacheEventListener listener =
                new CatalogCacheEventListener(cacheInvalidator);

        listener.onCategoryChanged(new CategoryChangedEvent());

        verify(cacheInvalidator).evictCategories();
        verify(cacheInvalidator).evictCatalog();
        verifyNoMoreInteractions(cacheInvalidator);
    }
}
