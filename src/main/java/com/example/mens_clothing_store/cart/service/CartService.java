package com.example.mens_clothing_store.cart.service;

import com.example.mens_clothing_store.cart.dto.request.AddCartItemRequest;
import com.example.mens_clothing_store.cart.dto.request.UpdateCartItemRequest;
import com.example.mens_clothing_store.cart.dto.response.CartItemResponse;
import com.example.mens_clothing_store.cart.dto.response.CartResponse;
import com.example.mens_clothing_store.cart.mapper.CartMapper;
import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.model.CartItem;
import com.example.mens_clothing_store.cart.repository.CartRepository;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.repository.ProductImageRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import com.example.mens_clothing_store.common.exception.CartCreationException;
import com.example.mens_clothing_store.common.exception.CartNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductVariantNotFound;
import com.example.mens_clothing_store.user.model.Users;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageRepository productImageRepository;
    private final CartMapper cartMapper;

    @Transactional
    public void createForUser(Users user) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        try {
            cartRepository.saveAndFlush(new Cart(user));
        } catch (RuntimeException ex) {
            throw new CartCreationException("Could not create cart", ex);
        }
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        Cart cart = findCart(userId);
        return cartMapper.toCartResponse(cart, loadImages(cart));
    }

    @Transactional
    public CartItemResponse addItem(Long userId, AddCartItemRequest request) {
        Cart cart = findCart(userId);

        ProductVariant variant = productVariantRepository
                .findByIdWithDetails(request.variantId())
                .orElseThrow(() -> new ProductVariantNotFound("Variant not found"));

        if (!variant.getProductColor().getProduct().isActive()) {
            throw new IllegalArgumentException("Product is inactive");
        }

        CartItem item = cart.addItem(variant, request.quantity());
        cartRepository.saveAndFlush(cart);

        return cartMapper.toItemResponse(item, loadImages(item.getVariant()));
    }

    @Transactional
    public CartItemResponse updateItem(
            Long userId,
            Long itemId,
            UpdateCartItemRequest request
    ) {
        Cart cart = findCart(userId);
        CartItem item = cart.changeQuantity(itemId, request.quantity());

        return cartMapper.toItemResponse(item, loadImages(item.getVariant()));
    }

    @Transactional
    public void removeItem(Long userId, Long itemId) {
        Cart cart = findCart(userId);
        cart.removeItem(itemId);
    }

    private Cart findCart(Long userId) {
        return cartRepository.findByUserIdWithItems(userId)
                .orElseThrow(() -> new CartNotFoundException("Cart not found"));
    }

    private List<ProductImage> loadImages(Cart cart) {
        Set<Long> productIds = cart.getItems().stream()
                .map(item -> item.getVariant().getProductColor().getProduct().getId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        return loadImages(productIds);
    }

    private List<ProductImage> loadImages(ProductVariant variant) {
        Long productId = variant.getProductColor().getProduct().getId();

        if (productId == null) {
            return List.of();
        }

        return loadImages(Set.of(productId));
    }

    private List<ProductImage> loadImages(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }

        return productImageRepository.findAllByProductIdsWithDetails(productIds);
    }
}
