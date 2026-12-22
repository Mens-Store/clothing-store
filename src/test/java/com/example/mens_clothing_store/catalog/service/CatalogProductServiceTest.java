package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogCacheKey;
import com.example.mens_clothing_store.catalog.cache.CatalogCacheReader;
import com.example.mens_clothing_store.catalog.cache.CatalogPage;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.repository.ProductColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductImageRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogProductServiceTest {

    @Mock
    private CatalogCacheReader catalogCacheReader;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductColorRepository productColorRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private ProductImageRepository productImageRepository;

    @Mock
    private ProductMapper productMapper;

    private CatalogProductService service;

    @BeforeEach
    void setUp() {
        service = new CatalogProductService(
                catalogCacheReader,
                productRepository,
                productColorRepository,
                productVariantRepository,
                productImageRepository,
                productMapper
        );
    }

    @Test
    void getAllProductsBuildsCacheKeyAndReconstructsPage() {
        CatalogProductFilter filter = new CatalogProductFilter(
                3L,
                new BigDecimal("100.00"),
                new BigDecimal("200.00")
        );
        Pageable pageable = PageRequest.of(1, 10);
        CatalogProductResponse item = new CatalogProductResponse(
                1L,
                "Oxford Shirt",
                "Shirts",
                new BigDecimal("100.00"),
                "/uploads/products/shirt.jpg"
        );
        when(catalogCacheReader.getPage(
                anyString(),
                eq(filter),
                eq(pageable)
        )).thenReturn(new CatalogPage(List.of(item), 42));

        Page<CatalogProductResponse> result = service.getAllProducts(filter, pageable);

        assertThat(result.getContent()).containsExactly(item);
        assertThat(result.getTotalElements()).isEqualTo(42);
        assertThat(result.getPageable()).isEqualTo(pageable);
        verify(catalogCacheReader).getPage(
                CatalogCacheKey.forCatalog(filter, pageable),
                filter,
                pageable
        );
    }

    @Test
    void getAllProductsRejectsInvalidPriceRangeBeforeCacheLookup() {
        CatalogProductFilter filter = new CatalogProductFilter(
                null,
                new BigDecimal("200.00"),
                new BigDecimal("100.00")
        );

        assertThatThrownBy(() -> service.getAllProducts(
                filter,
                PageRequest.of(0, 20)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Minimum price cannot be greater than maximum price");

        verifyNoInteractions(catalogCacheReader, productRepository, productMapper);
    }
}
