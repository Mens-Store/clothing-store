package com.example.mens_clothing_store.cart.mapper;

import com.example.mens_clothing_store.cart.dto.response.CartItemResponse;
import com.example.mens_clothing_store.cart.dto.response.CartResponse;
import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.model.CartItem;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class CartMapper {

    private static final Comparator<ProductImage> IMAGE_PRIORITY =
            Comparator.comparing((ProductImage image) -> !image.isPrimary())
                    .thenComparing(
                            ProductImage::getSortOrder,
                            Comparator.nullsLast(Integer::compareTo)
                    )
                    .thenComparing(
                            ProductImage::getId,
                            Comparator.nullsLast(Long::compareTo)
                    );

    private final ImageStorageService imageStorageService;

    public CartResponse toCartResponse(Cart cart, List<ProductImage> images) {
        List<CartItemResponse> itemResponses = cart.getItems().stream()
                .map(item -> toItemResponse(item, images))
                .toList();

        BigDecimal totalPrice = itemResponses.stream()
                .map(CartItemResponse::totalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(
                cart.getId(),
                itemResponses,
                cart.getTotalQuantity(),
                totalPrice
        );
    }

    public CartItemResponse toItemResponse(
            CartItem item,
            List<ProductImage> images
    ) {
        ProductVariant variant = item.getVariant();
        ProductColor productColor = variant.getProductColor();
        Product product = productColor.getProduct();

        int quantity = item.getQuantity();
        BigDecimal price = variant.getPrice();
        BigDecimal totalPrice = price.multiply(BigDecimal.valueOf(quantity));

        InventoryBalance balance = variant.getInventoryBalance();
        int availableQuantity = balance == null
                ? 0
                : Math.max(0, balance.getAvailableQuantity());

        boolean available = variant.isActive()
                && product.isActive()
                && availableQuantity >= quantity;

        return new CartItemResponse(
                item.getId(),
                variant.getId(),
                product.getName(),
                productColor.getColor().getName(),
                variant.getSize().getName(),
                resolveImageUrl(product, productColor, images),
                price,
                quantity,
                totalPrice,
                availableQuantity,
                available
        );
    }

    private String resolveImageUrl(
            Product product,
            ProductColor productColor,
            List<ProductImage> images
    ) {
        if (images == null || images.isEmpty()) {
            return null;
        }

        List<ProductImage> productImages = images.stream()
                .filter(image -> Objects.equals(
                        image.getProduct().getId(),
                        product.getId()
                ))
                .toList();

        ProductImage selected = productImages.stream()
                .filter(image -> image.getProductColor() != null
                        && Objects.equals(
                                image.getProductColor().getId(),
                                productColor.getId()
                        ))
                .min(IMAGE_PRIORITY)
                .orElseGet(() -> productImages.stream()
                        .filter(image -> image.getProductColor() == null)
                        .min(IMAGE_PRIORITY)
                        .orElse(null));

        if (selected == null) {
            return null;
        }

        return imageStorageService.getImageUrl(selected.getStorageKey());
    }
}
