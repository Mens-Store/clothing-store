package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogChangedEvent;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.*;
import com.example.mens_clothing_store.catalog.repository.*;
import com.example.mens_clothing_store.common.exception.*;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ProductVariantService {

    private final ProductVariantRepository productVariantRepository;
    private final SizeRepository sizeRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductMapper productMapper;
    private final ApplicationEventPublisher eventPublisher;

    public ProductVariantService(
            ProductVariantRepository productVariantRepository,
            SizeRepository sizeRepository,
            ProductColorRepository productColorRepository,
            ProductMapper productMapper,
            ApplicationEventPublisher eventPublisher
    ) {
        this.productVariantRepository = productVariantRepository;
        this.sizeRepository = sizeRepository;
        this.productMapper = productMapper;
        this.productColorRepository = productColorRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void createVariants(
            ProductColor productColor,
            List<ProductVariantCreateRequest> requests
    ) {
        if (requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException(
                    "Variants list cannot be empty"
            );
        }

        Set<String> skus = new HashSet<>();
        Set<Long> sizeIds = new HashSet<>();

        for (ProductVariantCreateRequest request : requests) {

            if (!skus.add(request.sku())) {
                throw new DuplicateSkuException(
                        "Duplicate SKU in request: " + request.sku()
                );
            }

            if (!sizeIds.add(request.sizeId())) {
                throw new DuplicateProductVariantException(
                        "Duplicate size in product color"
                );
            }

            if (productVariantRepository.existsBySku(request.sku())) {
                throw new DuplicateSkuException(
                        "SKU already exists: " + request.sku()
                );
            }

            Size size = sizeRepository.findById(request.sizeId())
                    .orElseThrow(() ->
                            new SizeNotFoundException("Size not found")
                    );

            BigDecimal price = request.price() != null
                    ? request.price()
                    : productColor.getProduct().getBasePrice();

            ProductVariant variant = new ProductVariant(
                    productColor,
                    request.sku(),
                    size,
                    price
            );

            InventoryBalance balance = new InventoryBalance(variant);
            variant.attachInventoryBalance(balance);

            productColor.addVariant(variant);
        }

        eventPublisher.publishEvent(new CatalogChangedEvent());
    }

    @Transactional
    public ProductVariantResponse createVariant(
            Long productColorId,
            ProductVariantCreateRequest request
    ) {
        ProductColor productColor = productColorRepository.findById(productColorId)
                .orElseThrow(() ->
                        new ProductColorNotFoundException("Product color not found")
                );

        if (productVariantRepository.existsBySku(request.sku())) {
            throw new DuplicateSkuException(
                    "SKU already exists: " + request.sku()
            );
        }

        if (productVariantRepository.existsByProductColorIdAndSizeId(
                productColorId,
                request.sizeId()
        )) {
            throw new DuplicateProductVariantException(
                    "This size already exists for this color"
            );
        }

        Size size = sizeRepository.findById(request.sizeId())
                .orElseThrow(() ->
                        new SizeNotFoundException("Size not found")
                );

        BigDecimal price = request.price() != null
                ? request.price()
                : productColor.getProduct().getBasePrice();

        ProductVariant variant = new ProductVariant(
                productColor,
                request.sku(),
                size,
                price
        );

        InventoryBalance balance = new InventoryBalance(variant);
        variant.attachInventoryBalance(balance);

        productColor.addVariant(variant);

        eventPublisher.publishEvent(new CatalogChangedEvent());

        return productMapper.toProductVariantResponse(variant);
    }

    @Transactional(readOnly = true)
    public PagedModel<ProductVariantResponse> getAllVariants(Pageable pageable) {
        Page<ProductVariantResponse> responsePage = productVariantRepository.findAll(pageable)
                .map(productMapper::toProductVariantResponse);

        return new PagedModel<>(responsePage);
    }

    @Transactional(readOnly = true)
    public ProductVariantResponse getVariantById(Long variantId) {
        return productMapper.toProductVariantResponse(productVariantRepository.findById(variantId).
                orElseThrow(() -> new ProductVariantNotFound("Variant not found")));
    }

    @Transactional
    public ProductVariantResponse updateVariant(
            Long variantId,
            ProductVariantUpdateRequest request
    ) {
        ProductVariant variant = productVariantRepository.findById(variantId)
                .orElseThrow(() ->
                        new ProductVariantNotFoundException("Variant not found")
                );

        if (productVariantRepository.existsBySkuAndIdNot(
                request.sku(),
                variantId
        )) {
            throw new DuplicateSkuException(
                    "SKU already exists: " + request.sku()
            );
        }

        variant.changeSku(request.sku());
        variant.changePrice(request.price());

        eventPublisher.publishEvent(new CatalogChangedEvent());

        return productMapper.toProductVariantResponse(variant);
    }

}