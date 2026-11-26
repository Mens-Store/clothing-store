package com.example.mens_clothing_store.inventory.dto.response;

public record InventoryBalanceResponse(
        Long id,
        Long variantId,
        String productName,
        String categoryName,
        String sku,
        String colorName,
        String sizeName,
        Integer stockQuantity,
        Integer reservedQuantity,
        Integer availableQuantity,
        Integer lowStockThreshold,
        boolean lowStock
) {}