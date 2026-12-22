package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogChangedEvent;
import com.example.mens_clothing_store.catalog.dto.response.ProductImageResponse;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.repository.ProductImageRepository;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.common.exception.ProductImageLimitExceededException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

@Service
public class ProductImageService {

    private static final int MAX_IMAGES = 10;

    private final ImageStorageService imageStorageService;
    private final ProductImageRepository productImageRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ProductImageService(
            ImageStorageService imageStorageService,
            ProductImageRepository productImageRepository,
            ApplicationEventPublisher eventPublisher
    ) {
        this.imageStorageService = imageStorageService;
        this.productImageRepository = productImageRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void createImages(
            Product product,
            ProductColor productColor,
            List<MultipartFile> images
    ) {
        if (images == null || images.isEmpty()) {
            return;
        }

        if (images.size() > MAX_IMAGES) {
            throw new ProductImageLimitExceededException(
                    "A product can have at most 10 images"
            );
        }

        List<String> savedKeys = new ArrayList<>();

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCompletion(int status) {

                        if (status == STATUS_ROLLED_BACK) {
                            savedKeys.forEach(imageStorageService::deleteImage);
                        }
                    }
                }
        );

        for (int i = 0; i < images.size(); i++) {

            MultipartFile file = images.get(i);

            String storageKey = imageStorageService.saveImage(file);

            savedKeys.add(storageKey);

            ProductImage productImage = new ProductImage(
                    product,
                    productColor,
                    storageKey
            );

            product.addImage(productImage);

            productImage.setStorageKey(storageKey);
            productImage.setSortOrder(i);
            productImage.setPrimary(i == 0);
        }

        eventPublisher.publishEvent(new CatalogChangedEvent());
    }

    @Transactional(readOnly = true)
    public List<ProductImageResponse> getImageResponses(Long productId) {

        return productImageRepository
                .findAllByProductIdOrderBySortOrderAsc(productId)
                .stream()
                .map(image -> new ProductImageResponse(
                        image.getId(),
                        imageStorageService.getImageUrl(image.getStorageKey()),
                        image.getSortOrder(),
                        image.isPrimary()
                ))
                .toList();
    }
}