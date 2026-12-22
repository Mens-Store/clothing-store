package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogCacheKey;
import com.example.mens_clothing_store.catalog.cache.CatalogCacheReader;
import com.example.mens_clothing_store.catalog.cache.CatalogPage;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductColorResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductDetailsResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.repository.ProductColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductImageRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import com.example.mens_clothing_store.common.exception.ProductNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogProductService {

    private final CatalogCacheReader catalogCacheReader;
    private final ProductRepository productRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductMapper productMapper;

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

        String cacheKey = CatalogCacheKey.forCatalog(filter, pageable);
        CatalogPage page = catalogCacheReader.getPage(cacheKey, filter, pageable);

        return page.toPage(pageable);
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
