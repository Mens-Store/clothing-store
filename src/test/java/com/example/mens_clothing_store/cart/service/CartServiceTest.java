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
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import com.example.mens_clothing_store.common.exception.CartCreationException;
import com.example.mens_clothing_store.common.exception.CartItemNotFoundException;
import com.example.mens_clothing_store.common.exception.CartNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductVariantNotFound;
import com.example.mens_clothing_store.user.model.Users;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.example.mens_clothing_store.cart.CartTestData.addItem;
import static com.example.mens_clothing_store.cart.CartTestData.cart;
import static com.example.mens_clothing_store.cart.CartTestData.image;
import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private ProductImageRepository productImageRepository;

    @Mock
    private ImageStorageService imageStorageService;

    private CartService service;

    @BeforeEach
    void setUp() {
        CartMapper cartMapper = new CartMapper(imageStorageService);
        service = new CartService(
                cartRepository,
                productVariantRepository,
                productImageRepository,
                cartMapper
        );
    }

    @Test
    void getCartReturnsEmptyCartWithZeroTotals() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        CartResponse response = service.getCart(1L);

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.items()).isEmpty();
        assertThat(response.totalQuantity()).isZero();
        assertThat(response.totalPrice()).isEqualByComparingTo(BigDecimal.ZERO);
        verifyNoInteractions(productImageRepository);
    }

    @Test
    void getCartThrowsWhenCartIsMissing() {
        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCart(1L))
                .isInstanceOf(CartNotFoundException.class)
                .hasMessage("Cart not found");
    }

    @Test
    void getCartUsesOnlyCurrentUsersCart() {
        Users userA = user(1L, "a@example.com");
        Users userB = user(2L, "b@example.com");
        Cart cartA = cart(userA, 10L);
        Cart cartB = cart(userB, 20L);
        ProductVariant variantA = variant(100L, 1L, 1L, "1000.00", 10);
        ProductVariant variantB = variant(200L, 2L, 2L, "2000.00", 10);
        addItem(cartA, variantA, 1, 7L);
        addItem(cartB, variantB, 1, 8L);
        assertThat(cartB.getItems()).hasSize(1);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cartA));

        CartResponse response = service.getCart(1L);

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.items())
                .extracting(CartItemResponse::variantId)
                .containsExactly(100L);
        verify(cartRepository).findByUserIdWithItems(1L);
        verify(cartRepository, never()).findByUserIdWithItems(2L);
    }

    @Test
    void addItemCreatesNewItemAndReturnsItemResponse() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        ProductImage image = image(
                variant,
                50L,
                variant.getProductColor(),
                true,
                0,
                "products/shirt.jpg"
        );

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(100L))
                .thenReturn(Optional.of(variant));
        when(cartRepository.saveAndFlush(any(Cart.class)))
                .thenAnswer(invocation -> {
                    Cart saved = invocation.getArgument(0);
                    saved.getItems().forEach(item ->
                            ReflectionTestUtils.setField(item, "id", 500L)
                    );
                    return saved;
                });
        when(productImageRepository.findAllByProductIdsWithDetails(Set.of(1L)))
                .thenReturn(List.of(image));
        when(imageStorageService.getImageUrl("products/shirt.jpg"))
                .thenReturn("/uploads/products/shirt.jpg");

        CartItemResponse response = service.addItem(
                1L,
                new AddCartItemRequest(100L, 2)
        );

        assertThat(cart.getItems()).hasSize(1);
        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.variantId()).isEqualTo(100L);
        assertThat(response.productName()).isEqualTo("Classic Shirt");
        assertThat(response.colorName()).isEqualTo("Black");
        assertThat(response.sizeName()).isEqualTo("M");
        assertThat(response.imageUrl()).isEqualTo("/uploads/products/shirt.jpg");
        assertThat(response.price()).isEqualByComparingTo("1000.00");
        assertThat(response.quantity()).isEqualTo(2);
        assertThat(response.totalPrice()).isEqualByComparingTo("2000.00");
        assertThat(response.availableQuantity()).isEqualTo(10);
        assertThat(response.available()).isTrue();
        verify(cartRepository).saveAndFlush(cart);
    }

    @Test
    void addItemIncreasesQuantityOfExistingVariant() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem existing = addItem(cart, variant, 2, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(100L))
                .thenReturn(Optional.of(variant));

        CartItemResponse response = service.addItem(
                1L,
                new AddCartItemRequest(100L, 3)
        );

        assertThat(cart.getItems()).hasSize(1);
        assertThat(existing.getQuantity()).isEqualTo(5);
        assertThat(response.id()).isEqualTo(7L);
        assertThat(response.quantity()).isEqualTo(5);
        assertThat(response.totalPrice()).isEqualByComparingTo("5000.00");
        verify(cartRepository).saveAndFlush(cart);
    }

    @Test
    void addItemRejectsInactiveVariant() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        variant.deactivate();

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(100L))
                .thenReturn(Optional.of(variant));

        assertThatThrownBy(() -> service.addItem(
                1L,
                new AddCartItemRequest(100L, 1)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Variant is inactive");

        assertThat(cart.isEmpty()).isTrue();
        verify(cartRepository, never()).saveAndFlush(any(Cart.class));
    }

    @Test
    void addItemRejectsInactiveProduct() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        variant.getProductColor().getProduct().deactivate();

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(100L))
                .thenReturn(Optional.of(variant));

        assertThatThrownBy(() -> service.addItem(
                1L,
                new AddCartItemRequest(100L, 1)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Product is inactive");

        assertThat(cart.isEmpty()).isTrue();
        verify(cartRepository, never()).saveAndFlush(any(Cart.class));
    }

    @Test
    void addItemRejectsUnknownVariant() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(999L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addItem(
                1L,
                new AddCartItemRequest(999L, 1)
        ))
                .isInstanceOf(ProductVariantNotFound.class)
                .hasMessage("Variant not found");

        verify(cartRepository, never()).saveAndFlush(any(Cart.class));
    }

    @Test
    void addItemRejectsCumulativeQuantityAboveLimit() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem existing = addItem(cart, variant, 15, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productVariantRepository.findByIdWithDetails(100L))
                .thenReturn(Optional.of(variant));

        assertThatThrownBy(() -> service.addItem(
                1L,
                new AddCartItemRequest(100L, 6)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must not exceed 20");

        assertThat(existing.getQuantity()).isEqualTo(15);
        verify(cartRepository, never()).saveAndFlush(any(Cart.class));
    }

    @Test
    void updateItemChangesQuantity() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem item = addItem(cart, variant, 1, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        CartItemResponse response = service.updateItem(
                1L,
                7L,
                new UpdateCartItemRequest(8)
        );

        assertThat(item.getQuantity()).isEqualTo(8);
        assertThat(response.id()).isEqualTo(7L);
        assertThat(response.quantity()).isEqualTo(8);
        assertThat(response.totalPrice()).isEqualByComparingTo("8000.00");
        assertThat(response.available()).isTrue();
    }

    @Test
    void updateItemRejectsInvalidQuantity() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem item = addItem(cart, variant, 1, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.updateItem(
                1L,
                7L,
                new UpdateCartItemRequest(0)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must be positive");

        assertThatThrownBy(() -> service.updateItem(
                1L,
                7L,
                new UpdateCartItemRequest(21)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Quantity must not exceed 20");

        assertThat(item.getQuantity()).isEqualTo(1);
    }

    @Test
    void updateItemCannotTouchAnotherUsersItem() {
        Users userA = user(1L, "a@example.com");
        Cart cartA = cart(userA, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem ownItem = addItem(cartA, variant, 1, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cartA));

        assertThatThrownBy(() -> service.updateItem(
                1L,
                999L,
                new UpdateCartItemRequest(5)
        ))
                .isInstanceOf(CartItemNotFoundException.class)
                .hasMessage("Cart item not found");

        assertThat(ownItem.getQuantity()).isEqualTo(1);
        verify(cartRepository).findByUserIdWithItems(1L);
        verify(cartRepository, never()).findByUserIdWithItems(2L);
    }

    @Test
    void removeItemDeletesItem() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        addItem(cart, variant, 2, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        service.removeItem(1L, 7L);

        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void removedItemIsAbsentFromCartAndTotals() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant firstVariant = variant(100L, 1L, 1L, "1000.00", 10);
        ProductVariant secondVariant = variant(101L, 2L, 2L, "500.00", 10);
        addItem(cart, firstVariant, 2, 7L);
        addItem(cart, secondVariant, 1, 8L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        service.removeItem(1L, 7L);

        CartResponse response = service.getCart(1L);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).id()).isEqualTo(8L);
        assertThat(response.items().get(0).variantId()).isEqualTo(101L);
        assertThat(response.totalQuantity()).isEqualTo(1);
        assertThat(response.totalPrice()).isEqualByComparingTo("500.00");
    }

    @Test
    void removeItemCannotTouchAnotherUsersItem() {
        Users userA = user(1L, "a@example.com");
        Cart cartA = cart(userA, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        CartItem ownItem = addItem(cartA, variant, 1, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cartA));

        assertThatThrownBy(() -> service.removeItem(1L, 999L))
                .isInstanceOf(CartItemNotFoundException.class)
                .hasMessage("Cart item not found");

        assertThat(cartA.getItems()).containsExactly(ownItem);
        verify(cartRepository).findByUserIdWithItems(1L);
        verify(cartRepository, never()).findByUserIdWithItems(2L);
    }

    @Test
    void getCartMarksItemUnavailableWhenRequestedQuantityExceedsStock() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 3);
        addItem(cart, variant, 5, 7L);

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        CartResponse response = service.getCart(1L);

        CartItemResponse item = response.items().get(0);
        assertThat(item.availableQuantity()).isEqualTo(3);
        assertThat(item.available()).isFalse();
    }

    @Test
    void getCartPrefersColorSpecificImageOverProductImage() {
        Users user = user(1L, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(100L, 1L, 1L, "1000.00", 10);
        addItem(cart, variant, 1, 7L);
        ProductImage productImage = image(
                variant,
                50L,
                null,
                true,
                0,
                "products/product.jpg"
        );
        ProductImage colorImage = image(
                variant,
                51L,
                variant.getProductColor(),
                false,
                1,
                "products/color.jpg"
        );

        when(cartRepository.findByUserIdWithItems(1L))
                .thenReturn(Optional.of(cart));
        when(productImageRepository.findAllByProductIdsWithDetails(Set.of(1L)))
                .thenReturn(List.of(productImage, colorImage));
        when(imageStorageService.getImageUrl("products/color.jpg"))
                .thenReturn("/uploads/products/color.jpg");

        CartResponse response = service.getCart(1L);

        assertThat(response.items().get(0).imageUrl())
                .isEqualTo("/uploads/products/color.jpg");
    }

    @Test
    void createForUserPersistsCartForUser() {
        Users user = user(1L, "customer@example.com");

        service.createForUser(user);

        ArgumentCaptor<Cart> captor = ArgumentCaptor.forClass(Cart.class);
        verify(cartRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getUser()).isSameAs(user);
    }

    @Test
    void createForUserWrapsRepositoryFailure() {
        Users user = user(1L, "customer@example.com");
        DataIntegrityViolationException failure =
                new DataIntegrityViolationException("database failure");

        when(cartRepository.saveAndFlush(any(Cart.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> service.createForUser(user))
                .isInstanceOf(CartCreationException.class)
                .hasMessage("Could not create cart")
                .hasCause(failure);
    }
}
