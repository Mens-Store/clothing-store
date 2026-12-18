package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.repository.CatalogProductDao;
import com.example.mens_clothing_store.catalog.repository.ProductColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductImageRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogProductServiceTest {

    @Mock
    private CatalogProductDao catalogProductDao;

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

    @Mock
    private ImageStorageService imageStorageService;

    private CatalogProductService service;

    @BeforeEach
    void setUp() {
        service = new CatalogProductService(
                catalogProductDao,
                productRepository,
                productColorRepository,
                productVariantRepository,
                productImageRepository,
                productMapper,
                imageStorageService
        );
    }

    @Test
    void getAllProductsResolvesPrimaryImageStorageKeyToUploadUrl() {
        CatalogProductFilter filter = new CatalogProductFilter(null, null, null);
        Pageable pageable = PageRequest.of(0, 20);
        CatalogProductResponse row = new CatalogProductResponse(
                1L,
                "Oxford Shirt",
                "Shirts",
                new BigDecimal("100.00"),
                "products/shirt.jpg"
        );
        when(catalogProductDao.findAll(filter, pageable))
                .thenReturn(new PageImpl<>(List.of(row), pageable, 1));
        when(imageStorageService.getImageUrl("products/shirt.jpg"))
                .thenReturn("/uploads/products/shirt.jpg");

        Page<CatalogProductResponse> result =
                service.getAllProducts(filter, pageable);

        assertThat(result.getContent())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.id()).isEqualTo(1L);
                    assertThat(item.name()).isEqualTo("Oxford Shirt");
                    assertThat(item.categoryName()).isEqualTo("Shirts");
                    assertThat(item.priceFrom()).isEqualByComparingTo("100.00");
                    assertThat(item.primaryImage())
                            .isEqualTo("/uploads/products/shirt.jpg");
                });
        verify(imageStorageService).getImageUrl("products/shirt.jpg");
    }

    @Test
    void getAllProductsKeepsMissingPrimaryImageNull() {
        CatalogProductFilter filter = new CatalogProductFilter(null, null, null);
        Pageable pageable = PageRequest.of(0, 20);
        CatalogProductResponse row = new CatalogProductResponse(
                1L,
                "Oxford Shirt",
                "Shirts",
                new BigDecimal("100.00"),
                null
        );
        when(catalogProductDao.findAll(filter, pageable))
                .thenReturn(new PageImpl<>(List.of(row), pageable, 1));

        Page<CatalogProductResponse> result =
                service.getAllProducts(filter, pageable);

        assertThat(result.getContent())
                .singleElement()
                .satisfies(item -> assertThat(item.primaryImage()).isNull());
        verifyNoInteractions(imageStorageService);
    }

    @Test
    void getAllProductsRejectsInvalidPriceRange() {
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

        verifyNoInteractions(catalogProductDao, imageStorageService);
    }
}
