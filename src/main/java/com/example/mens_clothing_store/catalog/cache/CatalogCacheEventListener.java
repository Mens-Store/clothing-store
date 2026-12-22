package com.example.mens_clothing_store.catalog.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogCacheEventListener {

    private final CatalogCacheInvalidator cacheInvalidator;

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onCatalogChanged(CatalogChangedEvent event) {
        log.debug("Evicting catalog cache after catalog change");
        cacheInvalidator.evictCatalog();
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void onCategoryChanged(CategoryChangedEvent event) {
        log.debug("Evicting category and catalog caches after category change");
        cacheInvalidator.evictCategories();
        cacheInvalidator.evictCatalog();
    }
}
