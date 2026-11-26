package com.example.mens_clothing_store.catalog.mapper;

import com.example.mens_clothing_store.catalog.dto.response.ProductImageResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import org.springframework.stereotype.Service;

@Service
public class ProductMapper {

    public ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getCategory().getName(),
                product.getBasePrice(),
                product.isActive(),
                product.getVariants().stream()
                        .map(this::toProductVariantResponse)
                        .toList(),
                product.getImages()
                        .stream()
                        .map(this::toProductImageResponse)
                        .toList()
        );
    }

    public ProductImageResponse toProductImageResponse(ProductImage productImage) {
        return new ProductImageResponse(
                productImage.getId(),
                productImage.getStorageKey(),
                productImage.getSortOrder(),
                productImage.isPrimary()
        );
    }

    public ProductVariantResponse toProductVariantResponse(ProductVariant variant) {
        return new ProductVariantResponse(
                variant.getId(),
                variant.getSku(),
                variant.getColor().getName(),
                variant.getSize().getName(),
                variant.getPrice(),
                variant.getInventoryBalance().getStockQuantity()
        );
    }
}