package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.request.CategoryCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import com.example.mens_clothing_store.catalog.service.CatalogProductService;
import com.example.mens_clothing_store.catalog.service.CategoryService;
import com.example.mens_clothing_store.catalog.service.ProductService;
import com.example.mens_clothing_store.config.TestContainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class CatalogCacheFailureIntegrationTest {

    @Autowired
    private CatalogProductService catalogProductService;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private SizeRepository sizeRepository;

    @MockitoBean
    private CacheManager cacheManager;

    private Cache failingCache;

    @BeforeEach
    void setUpFailingCache() {
        failingCache = mock(Cache.class);
        when(failingCache.getName()).thenReturn("catalogProducts");
        when(failingCache.get(any()))
                .thenThrow(new IllegalStateException("Redis unavailable"));
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(failingCache).put(any(), any());
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(failingCache).clear();

        when(cacheManager.getCache(anyString())).thenReturn(failingCache);
    }

    @Test
    void catalogReadFallsBackToDatabaseWhenRedisIsUnavailable() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        ProductResponse product = createProduct(category, color, size);

        Page<CatalogProductResponse> page = catalogProductService.getAllProducts(
                new CatalogProductFilter(category.getId(), null, null),
                PageRequest.of(0, 20)
        );

        assertThat(page.getContent())
                .extracting(CatalogProductResponse::id)
                .containsExactly(product.id());
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    void writeOperationsSucceedWhenCacheInvalidationFails() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        ProductResponse product = createProduct(category, color, size);

        assertThatCode(() -> categoryService.createCategory(
                new CategoryCreateRequest(
                        "New Category " + UUID.randomUUID(),
                        "new-category-" + UUID.randomUUID(),
                        null
                )
        )).doesNotThrowAnyException();

        String updatedName = "Updated Product " + UUID.randomUUID();

        assertThatCode(() -> productService.updateProduct(
                product.id(),
                new ProductUpdateRequest(
                        updatedName,
                        "Updated description",
                        category.getId(),
                        new BigDecimal("100.00"),
                        true
                )
        )).doesNotThrowAnyException();

        assertThat(catalogProductService.getAllProducts(
                new CatalogProductFilter(category.getId(), null, null),
                PageRequest.of(0, 20)
        ).getContent()).singleElement().satisfies(item ->
                assertThat(item.name()).isEqualTo(updatedName)
        );
        assertThat(categoryService.getAllCategories())
                .extracting(CategoryResponse::name)
                .anyMatch(name -> name.startsWith("New Category "));
    }

    private Category saveCategory() {
        String suffix = UUID.randomUUID().toString();
        return categoryRepository.save(new Category(
                "Failure Category " + suffix,
                "failure-category-" + suffix,
                null,
                new ArrayList<>(),
                true
        ));
    }

    private Color saveColor() {
        String suffix = UUID.randomUUID().toString();
        return colorRepository.save(new Color(
                "Failure Color " + suffix,
                "FC-" + suffix,
                "#000000"
        ));
    }

    private Size saveSize() {
        return sizeRepository.save(new Size("Failure Size " + UUID.randomUUID(), 1));
    }

    private ProductResponse createProduct(Category category, Color color, Size size) {
        String suffix = UUID.randomUUID().toString();
        return productService.createProduct(
                new ProductCreateRequest(
                        "Failure Product " + suffix,
                        "Test description",
                        category.getId(),
                        new BigDecimal("100.00"),
                        List.of(new ProductColorCreateRequest(
                                color.getId(),
                                List.of(new ProductVariantCreateRequest(
                                        "FAIL-SKU-" + suffix,
                                        size.getId(),
                                        new BigDecimal("120.00")
                                )),
                                List.of()
                        )),
                        List.of()
                ),
                List.of()
        );
    }
}
