package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogChangedEvent;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.repository.ProductColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import com.example.mens_clothing_store.common.exception.ProductColorNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductVariantNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductColorService {

    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ProductColorService(
            ProductColorRepository productColorRepository,
            ProductVariantRepository productVariantRepository,
            ApplicationEventPublisher eventPublisher
    ) {
        this.productColorRepository = productColorRepository;
        this.productVariantRepository = productVariantRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void changeDefaultVariant(
            Long productColorId,
            Long variantId
    ) {
        ProductColor productColor = productColorRepository.findById(productColorId)
                .orElseThrow(() ->
                        new ProductColorNotFoundException("Product color not found")
                );

        ProductVariant variant = productVariantRepository
                .findByIdAndProductColorId(variantId, productColorId)
                .orElseThrow(() ->
                        new ProductVariantNotFoundException("Variant not found")
                );

        productColor.changeDefaultVariant(variant);

        eventPublisher.publishEvent(new CatalogChangedEvent());
    }
}
