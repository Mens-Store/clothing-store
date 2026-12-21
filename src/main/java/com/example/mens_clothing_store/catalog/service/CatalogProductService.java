package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.response.*;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.*;
import com.example.mens_clothing_store.catalog.repository.*;
import com.example.mens_clothing_store.common.exception.ProductNotFoundException;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogProductService {

    private final CatalogProductDao catalogProductDao;
    private final ProductRepository productRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductMapper productMapper;
    private final ImageStorageService imageStorageService;

    public Page<CatalogProductResponse> getAllProducts(
            CatalogProductFilter filter,
            Pageable pageable
    ) {
        if (filter.minPrice() != null
                && filter.maxPrice() != null
                && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new IllegalArgumentException(
                    "Minimum price cannot be greater than maximum price"
            );
        }

        return catalogProductDao.findAll(filter, pageable)
                .map(row -> new CatalogProductResponse(
                        row.id(),
                        row.name(),
                        row.categoryName(),
                        row.priceFrom(),
                        row.primaryImage() == null
                                ? null
                                : imageStorageService.getImageUrl(row.primaryImage())
                ));
    }

    public ProductDetailsResponse getProductById(Long productId) {

        Product product = productRepository.findByIdAndActiveTrue(productId)
                .orElseThrow(() ->
                        new ProductNotFoundException(
                                "Product not found: " + productId
                        )
                );

        List<ProductColor> colors =
                productColorRepository.findAllByProductIdWithColor(productId);

        List<ProductVariant> variants =
                productVariantRepository.findActiveByProductId(productId);

        List<ProductImage> images =
                productImageRepository.findAllByProductId(productId);

        Map<Long, List<ProductVariant>> variantsByColor =
                variants.stream()
                        .collect(Collectors.groupingBy(
                                variant -> variant.getProductColor().getId()
                        ));

        List<ProductColorResponse> colorResponses = colors.stream()
                .map(color -> toCatalogColorResponse(
                        color,
                        variantsByColor.getOrDefault(color.getId(), List.of()),
                        images
                ))
                .toList();

        ProductVariant defaultVariant = variants.stream()
                .filter(ProductVariant::isDefaultVariant)
                .findFirst()
                .orElseGet(() -> variants.stream().findFirst().orElse(null));

        return new ProductDetailsResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getCategory().getName(),

                defaultVariant != null ? defaultVariant.getId() : null,
                defaultVariant != null
                        ? defaultVariant.getProductColor().getId()
                        : null,
                defaultVariant != null
                        ? defaultVariant.getSize().getId()
                        : null,

                images.stream()
                        .filter(image -> image.getProductColor() == null)
                        .map(productMapper::toProductImageResponse)
                        .toList(),

                colorResponses
        );
    }

    private ProductColorResponse toCatalogColorResponse(
            ProductColor productColor,
            List<ProductVariant> variants,
            List<ProductImage> images
    ) {
        return new ProductColorResponse(
                productColor.getId(),
                productColor.getColor().getName(),
                productColor.getColor().getHexCode(),

                images.stream()
                        .filter(image -> image.getProductColor() != null)
                        .filter(image -> image.getProductColor().getId()
                                .equals(productColor.getId()))
                        .map(productMapper::toProductImageResponse)
                        .toList(),

                variants.stream()
                        .map(productMapper::toProductSizeResponse)
                        .toList()
        );
    }
}