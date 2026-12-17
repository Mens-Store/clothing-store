package com.example.mens_clothing_store.cart;

import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.model.CartItem;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.user.model.Users;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;

public final class CartTestData {

    private CartTestData() {
    }

    public static Users user(long id, String email) {
        Users user = Users.register(email, "+79990000000", "encoded-password");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static Cart cart(Users user, long id) {
        Cart cart = new Cart(user);
        ReflectionTestUtils.setField(cart, "id", id);
        return cart;
    }

    public static ProductVariant variant(
            long variantId,
            long productId,
            long productColorId,
            String price,
            int stock
    ) {
        Category category = new Category(
                "Shirts",
                "shirts",
                null,
                new ArrayList<>(),
                true
        );
        ReflectionTestUtils.setField(category, "id", 1L);

        Product product = new Product(
                "Classic Shirt",
                "Classic cotton shirt",
                category,
                new BigDecimal(price)
        );
        ReflectionTestUtils.setField(product, "id", productId);

        Color color = new Color("Black", "BLACK", "#000000");
        ReflectionTestUtils.setField(color, "id", 1L);

        ProductColor productColor = new ProductColor(product, color);
        ReflectionTestUtils.setField(productColor, "id", productColorId);

        Size size = new Size("M", 1);
        ReflectionTestUtils.setField(size, "id", 1L);

        ProductVariant variant = new ProductVariant(
                productColor,
                "SKU-" + variantId,
                size,
                new BigDecimal(price)
        );
        ReflectionTestUtils.setField(variant, "id", variantId);

        InventoryBalance balance = new InventoryBalance(variant);
        variant.attachInventoryBalance(balance);

        if (stock > 0) {
            balance.receive(stock);
        }

        return variant;
    }

    public static CartItem addItem(
            Cart cart,
            ProductVariant variant,
            int quantity,
            long itemId
    ) {
        CartItem item = cart.addItem(variant, quantity);
        ReflectionTestUtils.setField(item, "id", itemId);
        return item;
    }

    public static ProductImage image(
            ProductVariant variant,
            long imageId,
            ProductColor productColor,
            boolean primary,
            int sortOrder,
            String storageKey
    ) {
        ProductImage image = new ProductImage(
                variant.getProductColor().getProduct(),
                productColor,
                storageKey
        );
        ReflectionTestUtils.setField(image, "id", imageId);
        image.setPrimary(primary);
        image.setSortOrder(sortOrder);
        return image;
    }
}
