package com.example.mens_clothing_store.catalog.mapper;

import com.example.mens_clothing_store.catalog.dto.response.ProductImageResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductImage;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class ProductMapperTest {

    @TempDir
    Path uploadDirectory;

    @Test
    void toProductImageResponseConvertsStorageKeyToUploadUrl() {
        ProductMapper mapper = mapper();

        ProductImage image = new ProductImage(null, null, "products/shirt.jpg");
        image.setId(5L);
        image.setSortOrder(1);
        image.setPrimary(true);

        ProductImageResponse response = mapper.toProductImageResponse(image);

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.url()).isEqualTo("/uploads/products/shirt.jpg");
        assertThat(response.sortOrder()).isEqualTo(1);
        assertThat(response.primary()).isTrue();
    }

    @Test
    void toResponseReturnsUploadUrlsForCommonAndColorImages() {
        ProductMapper mapper = mapper();
        Category category = new Category(
                "Shirts",
                "shirts",
                null,
                new ArrayList<>(),
                true
        );
        Product product = new Product(
                "Oxford Shirt",
                "Classic shirt",
                category,
                new BigDecimal("100.00")
        );
        Color color = new Color("Black", "BLACK", "#000000");
        ProductColor productColor = new ProductColor(product, color);
        ReflectionTestUtils.setField(productColor, "id", 3L);
        product.addColor(productColor);

        ProductImage commonImage = new ProductImage(
                product,
                null,
                "products/common.jpg"
        );
        commonImage.setSortOrder(1);
        product.addImage(commonImage);

        ProductImage colorImage = new ProductImage(
                product,
                productColor,
                "products/black.jpg"
        );
        colorImage.setSortOrder(2);
        product.addImage(colorImage);

        ProductResponse response = mapper.toResponse(product);

        assertThat(response.commonImages())
                .extracting(ProductImageResponse::url)
                .containsExactly("/uploads/products/common.jpg");
        assertThat(response.colors())
                .singleElement()
                .satisfies(item -> assertThat(item.images())
                        .extracting(ProductImageResponse::url)
                        .containsExactly("/uploads/products/black.jpg"));
    }

    private ProductMapper mapper() {
        return new ProductMapper(
                new ImageStorageService(uploadDirectory.toString())
        );
    }
}
