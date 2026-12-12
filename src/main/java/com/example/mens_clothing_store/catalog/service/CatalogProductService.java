package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.response.*;
import com.example.mens_clothing_store.catalog.model.*;
import com.example.mens_clothing_store.catalog.repository.*;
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
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final SizeRepository sizeRepository;

    public Page<CatalogProductResponse> getCatalog(
            CatalogProductFilter filter,
            Pageable pageable
    ) {
        validateFilter(filter);

        return catalogProductDao.findProducts(filter, pageable);
    }

    public ProductDetailsResponse getProductDetails(Long productId) {

        Product product = productRepository.findByIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                ));

        List<ProductVariant> variants =
                productVariantRepository.findActiveVariantsWithDetails(
                        productId
                );

        List<Size> allSizes =
                sizeRepository.findAllByOrderBySortOrderAsc();

        List<ProductImage> images =
                productImageRepository
                        .findAllByProduct_IdOrderBySortOrderAscIdAsc(
                                productId
                        );

        // Группируем варианты по цветам.
        Map<Long, List<ProductVariant>> variantsByColor =
                variants.stream()
                        .collect(Collectors.groupingBy(
                                variant -> variant.getProductColor().getId(),
                                LinkedHashMap::new,
                                Collectors.toList()
                        ));

        // Общие фотографии, не привязанные к цвету.
        List<ProductImageResponse> commonImages = images.stream()
                .filter(image -> image.getProductColor() == null)
                .map(this::mapImage)
                .toList();

        List<ProductColorResponse> colors = new ArrayList<>();

        for (List<ProductVariant> colorVariants : variantsByColor.values()) {

            ProductColor productColor =
                    colorVariants.getFirst().getProductColor();

            Color color = productColor.getColor();

            // Фотографии конкретного ProductColor.
            List<ProductImageResponse> colorImages = images.stream()
                    .filter(image ->
                            image.getProductColor() != null
                                    && image.getProductColor().getId()
                                    .equals(productColor.getId())
                    )
                    .map(this::mapImage)
                    .toList();

            // Если фотографий цвета нет, используем общие.
            if (colorImages.isEmpty()) {
                colorImages = commonImages;
            }

            Map<Long, ProductVariant> variantsBySize =
                    colorVariants.stream()
                            .collect(Collectors.toMap(
                                    variant -> variant.getSize().getId(),
                                    Function.identity()
                            ));

            List<ProductSizeResponse> sizes = allSizes.stream()
                    .map(size -> mapSize(
                            size,
                            variantsBySize.get(size.getId())
                    ))
                    .toList();

            colors.add(new ProductColorResponse(
                    color.getId(),
                    color.getName(),
                    color.getHexCode(),
                    colorImages,
                    sizes
            ));
        }

        // Определяем вариант по умолчанию.
        ProductVariant defaultVariant = variants.stream()
                .filter(ProductVariant::isDefaultVariant)
                .findFirst()
                .orElseGet(() -> variants.stream()
                        .filter(variant ->
                                getAvailableQuantity(variant) > 0
                        )
                        .findFirst()
                        .orElse(variants.isEmpty() ? null : variants.getFirst())
                );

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
                colors
        );
    }

    private ProductSizeResponse mapSize(
            Size size,
            ProductVariant variant
    ) {
        if (variant == null) {
            return new ProductSizeResponse(
                    null,
                    size.getId(),
                    size.getName(),
                    size.getSortOrder(),
                    null,
                    0,
                    false
            );
        }

        int availableQuantity = getAvailableQuantity(variant);

        return new ProductSizeResponse(
                variant.getId(),
                size.getId(),
                size.getName(),
                size.getSortOrder(),
                variant.getPrice(),
                availableQuantity,
                availableQuantity > 0
        );
    }

    private int getAvailableQuantity(ProductVariant variant) {

        InventoryBalance balance = variant.getInventoryBalance();

        if (balance == null) {
            return 0;
        }

        return Math.max(0, balance.getAvailableQuantity());
    }

    private ProductImageResponse mapImage(ProductImage image) {
        return new ProductImageResponse(
                image.getId(),
                image.getStorageKey(),
                image.getSortOrder(),
                image.isPrimary()
        );
    }

    private void validateFilter(CatalogProductFilter filter) {

        if (filter.minPrice() != null &&
                filter.minPrice().signum() < 0) {
            throw new IllegalArgumentException(
                    "Minimum price cannot be negative"
            );
        }

        if (filter.maxPrice() != null &&
                filter.maxPrice().signum() < 0) {
            throw new IllegalArgumentException(
                    "Maximum price cannot be negative"
            );
        }

        if (filter.minPrice() != null &&
                filter.maxPrice() != null &&
                filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new IllegalArgumentException(
                    "Minimum price cannot be greater than maximum price"
            );
        }
    }
}
