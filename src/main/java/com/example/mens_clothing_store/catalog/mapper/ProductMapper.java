package com.example.mens_clothing_store.catalog.mapper;

import com.example.mens_clothing_store.catalog.dto.response.*;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProductMapper {

    private final ImageStorageService imageStorageService;

    public ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getCategory().getName(),
                product.getBasePrice(),
                product.isActive(),

                product.getColors().stream()
                        .map(this::toProductColorResponse)
                        .toList(),

                product.getImages().stream()
                        .filter(image -> image.getProductColor() == null)
                        .map(this::toProductImageResponse)
                        .toList()
        );
    }

    public ProductColorResponse toProductColorResponse(ProductColor productColor) {
        return new ProductColorResponse(
                productColor.getId(),
                productColor.getColor().getName(),
                productColor.getColor().getHexCode(),

                productColor.getProduct().getImages().stream()
                        .filter(image -> image.getProductColor() != null)
                        .filter(image -> image.getProductColor().getId()
                                .equals(productColor.getId()))
                        .map(this::toProductImageResponse)
                        .toList(),

                productColor.getVariants().stream()
                        .map(this::toProductSizeResponse)
                        .toList()
        );
    }

    public ProductImageResponse toProductImageResponse(ProductImage productImage) {
        return new ProductImageResponse(
                productImage.getId(),
                imageStorageService.getImageUrl(productImage.getStorageKey()),
                productImage.getSortOrder(),
                productImage.isPrimary()
        );
    }

    public ProductSizeResponse toProductSizeResponse(ProductVariant variant) {
        Integer availableQuantity =
                variant.getInventoryBalance().getStockQuantity()
                        - variant.getInventoryBalance().getReservedQuantity();

        return new ProductSizeResponse(
                variant.getId(),
                variant.getSize().getId(),
                variant.getSize().getName(),
                variant.getSize().getSortOrder(),
                variant.getPrice(),
                availableQuantity,
                variant.isActive() && availableQuantity > 0
        );
    }

    public ProductVariantResponse toProductVariantResponse(ProductVariant variant) {
        return new ProductVariantResponse(
                variant.getId(),
                variant.getSku(),
                variant.getSize().getName(),
                variant.getPrice(),
                variant.getInventoryBalance().getStockQuantity(),
                variant.isActive()
        );
    }
}