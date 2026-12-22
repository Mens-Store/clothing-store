package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.repository.CatalogProductDao;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogCacheReaderTest {

    @Mock
    private CatalogProductDao catalogProductDao;

    @Mock
    private ImageStorageService imageStorageService;

    private CatalogCacheReader reader;

    @BeforeEach
    void setUp() {
        reader = new CatalogCacheReader(catalogProductDao, imageStorageService);
    }

    @Test
    void getPageResolvesPrimaryImageStorageKeyToUploadUrl() {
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

        CatalogPage result = reader.getPage("key", filter, pageable);

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content())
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
    void getPageKeepsMissingPrimaryImageNull() {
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

        CatalogPage result = reader.getPage("key", filter, pageable);

        assertThat(result.content())
                .singleElement()
                .satisfies(item -> assertThat(item.primaryImage()).isNull());
        verifyNoInteractions(imageStorageService);
    }
}
