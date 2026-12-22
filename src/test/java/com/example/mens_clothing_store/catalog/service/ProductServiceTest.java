package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogChangedEvent;
import com.example.mens_clothing_store.catalog.dto.request.ProductUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductVariantService productVariantService;

    @Mock
    private ColorRepository colorRepository;

    @Mock
    private ProductImageService productImageService;

    @Mock
    private ProductMapper productMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(
                productRepository,
                categoryRepository,
                productVariantService,
                colorRepository,
                productImageService,
                productMapper,
                eventPublisher
        );
    }

    @Test
    void updateProductDeactivatesProductWhenActiveIsFalse() {
        Category category = category();
        Product product = new Product(
                "Old name",
                "Old description",
                category,
                new BigDecimal("100.00")
        );
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(category));
        ProductResponse expected = mock(ProductResponse.class);
        when(productMapper.toResponse(product)).thenReturn(expected);

        ProductUpdateRequest request = new ProductUpdateRequest(
                "New name",
                "New description",
                2L,
                new BigDecimal("150.00"),
                false
        );

        ProductResponse result = service.updateProduct(10L, request);

        assertThat(result).isSameAs(expected);
        assertThat(product.getName()).isEqualTo("New name");
        assertThat(product.getDescription()).isEqualTo("New description");
        assertThat(product.getBasePrice()).isEqualByComparingTo("150.00");
        assertThat(product.isActive()).isFalse();
        verify(eventPublisher).publishEvent(any(CatalogChangedEvent.class));
    }

    @Test
    void updateProductActivatesInactiveProductWhenActiveIsTrue() {
        Category category = category();
        Product product = new Product(
                "Old name",
                "Old description",
                category,
                new BigDecimal("100.00")
        );
        product.deactivate();

        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(category));
        ProductResponse expected = mock(ProductResponse.class);
        when(productMapper.toResponse(product)).thenReturn(expected);

        ProductUpdateRequest request = new ProductUpdateRequest(
                "New name",
                null,
                2L,
                new BigDecimal("150.00"),
                true
        );

        ProductResponse result = service.updateProduct(10L, request);

        assertThat(result).isSameAs(expected);
        assertThat(product.isActive()).isTrue();
        verify(eventPublisher).publishEvent(any(CatalogChangedEvent.class));
    }

    @Test
    void updateProductRejectsMissingActiveFlag() {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "New name",
                null,
                2L,
                new BigDecimal("150.00"),
                null
        );

        assertThatThrownBy(() -> service.updateProduct(10L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Active flag is required");

        verifyNoInteractions(productRepository, categoryRepository, productMapper, eventPublisher);
    }

    private static Category category() {
        return new Category(
                "Shirts",
                "shirts",
                null,
                new ArrayList<>(),
                true
        );
    }
}
