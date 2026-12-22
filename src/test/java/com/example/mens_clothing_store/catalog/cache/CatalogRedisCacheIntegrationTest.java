package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.request.CategoryCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductSizeResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.CatalogProductDao;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import com.example.mens_clothing_store.catalog.service.CatalogProductService;
import com.example.mens_clothing_store.catalog.service.CategoryService;
import com.example.mens_clothing_store.catalog.service.ProductColorService;
import com.example.mens_clothing_store.catalog.service.ProductService;
import com.example.mens_clothing_store.catalog.service.ProductVariantService;
import com.example.mens_clothing_store.common.cache.CacheNames;
import com.example.mens_clothing_store.common.cache.CacheProperties;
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
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class CatalogRedisCacheIntegrationTest {

    @Autowired
    private CatalogProductService catalogProductService;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductVariantService productVariantService;

    @Autowired
    private ProductColorService productColorService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private SizeRepository sizeRepository;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private CacheProperties cacheProperties;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoSpyBean
    private CatalogProductDao catalogProductDao;

    @BeforeEach
    void clearCaches() {
        clearCache(CacheNames.CATEGORIES);
        clearCache(CacheNames.CATALOG_PRODUCTS);
        clearInvocations(catalogProductDao);
    }

    @Test
    void catalogMissLoadsFromDatabaseThenHitComesFromRedis() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        String productName = "Shirt " + UUID.randomUUID();
        ProductResponse product = createProduct(category, color, size, productName);

        CatalogProductFilter filter = new CatalogProductFilter(category.getId(), null, null);
        Pageable pageable = PageRequest.of(0, 20);

        Page<CatalogProductResponse> first =
                catalogProductService.getAllProducts(filter, pageable);

        assertThat(first.getContent())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.id()).isEqualTo(product.id());
                    assertThat(item.name()).isEqualTo(productName);
                    assertThat(item.categoryName()).isEqualTo(category.getName());
                    assertThat(item.priceFrom()).isEqualByComparingTo("120.00");
                    assertThat(item.primaryImage()).isNull();
                });
        assertThat(first.getTotalElements()).isEqualTo(1);

        String key = catalogKey(filter, pageable);
        assertThat(redisTemplate.hasKey(key)).isTrue();
        String raw = redisTemplate.opsForValue().get(key);
        assertThat(raw)
                .contains("\"content\"")
                .contains("\"name\":\"" + productName + "\"")
                .contains("\"totalElements\":1")
                .doesNotContain("@class");
        assertThat(redisTemplate.getExpire(key, TimeUnit.SECONDS))
                .isPositive()
                .isLessThanOrEqualTo(cacheProperties.getCatalogTtl().toSeconds());
        verify(catalogProductDao, times(1)).findAll(filter, pageable);

        clearInvocations(catalogProductDao);
        Page<CatalogProductResponse> second =
                catalogProductService.getAllProducts(filter, pageable);

        assertThat(second.getContent()).isEqualTo(first.getContent());
        assertThat(second.getTotalElements()).isEqualTo(first.getTotalElements());
        verify(catalogProductDao, never()).findAll(any(), any());
    }

    @Test
    void catalogCacheUsesDifferentKeysForDifferentQueriesAndNormalizesPrices() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        createProduct(category, color, size, "Shirt " + UUID.randomUUID());

        Pageable pageable = PageRequest.of(0, 20, Sort.by("name").ascending());
        CatalogProductFilter firstFilter =
                new CatalogProductFilter(category.getId(), null, null);
        CatalogProductFilter priceFilter = new CatalogProductFilter(
                category.getId(),
                new BigDecimal("100.0"),
                new BigDecimal("200.00")
        );
        CatalogProductFilter equivalentPriceFilter = new CatalogProductFilter(
                category.getId(),
                new BigDecimal("100.00"),
                new BigDecimal("200")
        );

        catalogProductService.getAllProducts(firstFilter, pageable);
        catalogProductService.getAllProducts(priceFilter, pageable);
        catalogProductService.getAllProducts(equivalentPriceFilter, pageable);

        String firstKey = catalogKey(firstFilter, pageable);
        String priceKey = catalogKey(priceFilter, pageable);

        assertThat(firstKey).isNotEqualTo(priceKey);
        assertThat(redisTemplate.hasKey(firstKey)).isTrue();
        assertThat(redisTemplate.hasKey(priceKey)).isTrue();
        verify(catalogProductDao, times(1)).findAll(firstFilter, pageable);
        verify(catalogProductDao, times(1)).findAll(priceFilter, pageable);
        verify(catalogProductDao, never()).findAll(equivalentPriceFilter, pageable);

        Pageable otherPage = PageRequest.of(1, 10, Sort.by("price").descending());
        catalogProductService.getAllProducts(firstFilter, otherPage);
        String otherKey = catalogKey(firstFilter, otherPage);

        assertThat(otherKey).isNotIn(firstKey, priceKey);
        assertThat(redisTemplate.hasKey(otherKey)).isTrue();
        verify(catalogProductDao, times(1)).findAll(firstFilter, otherPage);
    }

    @Test
    void cachesUseConfiguredDifferentTtls() {
        categoryService.getAllCategories();
        CatalogProductFilter filter = new CatalogProductFilter(null, null, null);
        Pageable pageable = PageRequest.of(0, 20);
        catalogProductService.getAllProducts(filter, pageable);

        Long categoriesTtl = redisTemplate.getExpire(categoriesKey(), TimeUnit.SECONDS);
        Long catalogTtl = redisTemplate.getExpire(catalogKey(filter, pageable), TimeUnit.SECONDS);

        assertThat(categoriesTtl)
                .isPositive()
                .isLessThanOrEqualTo(cacheProperties.getCategoriesTtl().toSeconds());
        assertThat(catalogTtl)
                .isPositive()
                .isLessThanOrEqualTo(cacheProperties.getCatalogTtl().toSeconds());
        assertThat(categoriesTtl).isGreaterThan(catalogTtl);
    }

    @Test
    void creatingCategoryEvictsCategoriesAndCatalogCaches() {
        categoryService.getAllCategories();
        CatalogProductFilter filter = new CatalogProductFilter(null, null, null);
        Pageable pageable = PageRequest.of(0, 20);
        catalogProductService.getAllProducts(filter, pageable);

        assertThat(redisTemplate.hasKey(categoriesKey())).isTrue();
        String catalogKey = catalogKey(filter, pageable);
        assertThat(redisTemplate.hasKey(catalogKey)).isTrue();

        String slug = "new-category-" + UUID.randomUUID();
        String name = "New Category " + UUID.randomUUID();
        categoryService.createCategory(new CategoryCreateRequest(name, slug, null));

        assertThat(redisTemplate.hasKey(categoriesKey())).isFalse();
        assertThat(redisTemplate.hasKey(catalogKey)).isFalse();

        List<CategoryResponse> categories = categoryService.getAllCategories();
        assertThat(categories)
                .anySatisfy(category -> {
                    assertThat(category.slug()).isEqualTo(slug);
                    assertThat(category.name()).isEqualTo(name);
                });
        assertThat(redisTemplate.hasKey(categoriesKey())).isTrue();
    }

    @Test
    void productCreateUpdateAndDeleteEvictCatalogCache() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        CatalogProductFilter filter =
                new CatalogProductFilter(category.getId(), null, null);
        Pageable pageable = PageRequest.of(0, 20);

        Page<CatalogProductResponse> emptyPage =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(emptyPage.getContent()).isEmpty();
        String key = catalogKey(filter, pageable);
        assertThat(redisTemplate.hasKey(key)).isTrue();

        String productName = "Shirt " + UUID.randomUUID();
        ProductResponse product = createProduct(category, color, size, productName);

        assertThat(redisTemplate.hasKey(key)).isFalse();
        Page<CatalogProductResponse> afterCreate =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(afterCreate.getContent())
                .extracting(CatalogProductResponse::id)
                .containsExactly(product.id());

        String updatedName = "Updated Shirt " + UUID.randomUUID();
        productService.updateProduct(
                product.id(),
                new ProductUpdateRequest(
                        updatedName,
                        "Updated description",
                        category.getId(),
                        new BigDecimal("100.00"),
                        true
                )
        );

        assertThat(redisTemplate.hasKey(key)).isFalse();
        Page<CatalogProductResponse> afterUpdate =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(afterUpdate.getContent())
                .singleElement()
                .satisfies(item -> assertThat(item.name()).isEqualTo(updatedName));

        productService.deleteProductById(product.id());

        assertThat(redisTemplate.hasKey(key)).isFalse();
        Page<CatalogProductResponse> afterDelete =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(afterDelete.getContent())
                .extracting(CatalogProductResponse::id)
                .doesNotContain(product.id());
    }

    @Test
    void variantUpdateEvictsCatalogCacheAndRefreshesPrice() {
        Category category = saveCategory();
        Color color = saveColor();
        Size size = saveSize();
        ProductResponse product = createProduct(
                category,
                color,
                size,
                "Shirt " + UUID.randomUUID()
        );
        CatalogProductFilter filter =
                new CatalogProductFilter(category.getId(), null, null);
        Pageable pageable = PageRequest.of(0, 20);

        Page<CatalogProductResponse> before =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(before.getContent())
                .singleElement()
                .satisfies(item -> assertThat(item.priceFrom())
                        .isEqualByComparingTo("120.00"));
        String key = catalogKey(filter, pageable);
        assertThat(redisTemplate.hasKey(key)).isTrue();

        Long variantId = product.colors().get(0).sizes().get(0).variantId();
        String sku = productVariantService.getVariantById(variantId).sku();

        productVariantService.updateVariant(
                variantId,
                new ProductVariantUpdateRequest(sku, new BigDecimal("250.00"))
        );

        assertThat(redisTemplate.hasKey(key)).isFalse();
        Page<CatalogProductResponse> after =
                catalogProductService.getAllProducts(filter, pageable);
        assertThat(after.getContent())
                .singleElement()
                .satisfies(item -> assertThat(item.priceFrom())
                        .isEqualByComparingTo("250.00"));
    }

    @Test
    void productColorDefaultVariantChangeEvictsCatalogCache() {
        Category category = saveCategory();
        Color color = saveColor();
        Size firstSize = saveSize();
        Size secondSize = saveSize();
        ProductResponse product = createProductWithTwoVariants(
                category,
                color,
                firstSize,
                secondSize,
                "Shirt " + UUID.randomUUID()
        );
        CatalogProductFilter filter =
                new CatalogProductFilter(category.getId(), null, null);
        Pageable pageable = PageRequest.of(0, 20);

        catalogProductService.getAllProducts(filter, pageable);
        String key = catalogKey(filter, pageable);
        assertThat(redisTemplate.hasKey(key)).isTrue();

        Long productColorId = product.colors().get(0).id();
        List<ProductSizeResponse> sizes = product.colors().get(0).sizes();
        assertThat(sizes).hasSize(2);

        productColorService.changeDefaultVariant(
                productColorId,
                sizes.get(1).variantId()
        );

        assertThat(redisTemplate.hasKey(key)).isFalse();
        catalogProductService.getAllProducts(filter, pageable);
        assertThat(redisTemplate.hasKey(key)).isTrue();
    }

    @Test
    void configuredCacheSerializersRoundTripTypedDtosWithoutTypeInfo() {
        RedisCacheManager redisCacheManager = (RedisCacheManager) cacheManager;

        RedisCacheConfiguration catalogConfiguration =
                redisCacheManager.getCacheConfigurations().get(CacheNames.CATALOG_PRODUCTS);
        RedisSerializationContext.SerializationPair<Object> catalogPair =
                catalogConfiguration.getValueSerializationPair();
        CatalogPage originalPage = new CatalogPage(
                List.of(new CatalogProductResponse(
                        1L,
                        "Oxford Shirt",
                        "Shirts",
                        new BigDecimal("120.00"),
                        "/uploads/products/shirt.jpg"
                )),
                1
        );

        ByteBuffer catalogBytes = catalogPair.write(originalPage);
        String catalogJson = new String(
                catalogBytes.array(),
                StandardCharsets.UTF_8
        );
        Object restoredPage = catalogPair.read(catalogBytes);

        assertThat(restoredPage).isEqualTo(originalPage);
        assertThat(catalogJson).doesNotContain("@class");

        RedisCacheConfiguration categoriesConfiguration =
                redisCacheManager.getCacheConfigurations().get(CacheNames.CATEGORIES);
        RedisSerializationContext.SerializationPair<Object> categoriesPair =
                categoriesConfiguration.getValueSerializationPair();
        List<CategoryResponse> originalCategories = List.of(
                new CategoryResponse(1L, "Shirts", "shirts", null, true)
        );

        ByteBuffer categoriesBytes = categoriesPair.write(originalCategories);
        Object restoredCategories = categoriesPair.read(categoriesBytes);

        assertThat(restoredCategories).isEqualTo(originalCategories);
    }

    @Test
    void configuredJsonMapperSerializesJavaTimeValues() {
        JacksonJsonRedisSerializer<TimePayload> serializer =
                new JacksonJsonRedisSerializer<>(jsonMapper, TimePayload.class);
        TimePayload payload = new TimePayload(
                Instant.parse("2026-01-02T03:04:05Z"),
                LocalDateTime.of(2026, 1, 2, 3, 4, 5),
                new BigDecimal("123.45")
        );

        byte[] bytes = serializer.serialize(payload);
        TimePayload restored = serializer.deserialize(bytes);

        assertThat(restored).isEqualTo(payload);
    }

    private Category saveCategory() {
        String suffix = UUID.randomUUID().toString();
        return categoryRepository.save(new Category(
                "Category " + suffix,
                "category-" + suffix,
                null,
                new ArrayList<>(),
                true
        ));
    }

    private Color saveColor() {
        String suffix = UUID.randomUUID().toString();
        return colorRepository.save(new Color(
                "Color " + suffix,
                "C-" + suffix,
                "#000000"
        ));
    }

    private Size saveSize() {
        String suffix = UUID.randomUUID().toString();
        return sizeRepository.save(new Size("Size " + suffix, 1));
    }

    private ProductResponse createProduct(
            Category category,
            Color color,
            Size size,
            String name
    ) {
        return productService.createProduct(
                new ProductCreateRequest(
                        name,
                        "Test description",
                        category.getId(),
                        new BigDecimal("100.00"),
                        List.of(new ProductColorCreateRequest(
                                color.getId(),
                                List.of(new ProductVariantCreateRequest(
                                        "SKU-" + UUID.randomUUID(),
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

    private ProductResponse createProductWithTwoVariants(
            Category category,
            Color color,
            Size firstSize,
            Size secondSize,
            String name
    ) {
        return productService.createProduct(
                new ProductCreateRequest(
                        name,
                        "Test description",
                        category.getId(),
                        new BigDecimal("100.00"),
                        List.of(new ProductColorCreateRequest(
                                color.getId(),
                                List.of(
                                        new ProductVariantCreateRequest(
                                                "SKU-" + UUID.randomUUID(),
                                                firstSize.getId(),
                                                new BigDecimal("120.00")
                                        ),
                                        new ProductVariantCreateRequest(
                                                "SKU-" + UUID.randomUUID(),
                                                secondSize.getId(),
                                                new BigDecimal("130.00")
                                        )
                                ),
                                List.of()
                        )),
                        List.of()
                ),
                List.of()
        );
    }

    private String catalogKey(CatalogProductFilter filter, Pageable pageable) {
        return CacheNames.CATALOG_PRODUCTS
                + "::"
                + CatalogCacheKey.forCatalog(filter, pageable);
    }

    private String categoriesKey() {
        return CacheNames.CATEGORIES + "::all";
    }

    private void clearCache(String cacheName) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache != null) {
            cache.clear();
        }
    }

    private record TimePayload(
            Instant instant,
            LocalDateTime localDateTime,
            BigDecimal amount
    ) {
    }
}
