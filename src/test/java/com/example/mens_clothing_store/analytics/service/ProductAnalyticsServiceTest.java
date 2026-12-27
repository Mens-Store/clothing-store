package com.example.mens_clothing_store.analytics.service;

import com.example.mens_clothing_store.analytics.dto.TopProductsPageResponse;
import com.example.mens_clothing_store.analytics.model.FinancialAnalyticsType;
import com.example.mens_clothing_store.analytics.model.ProductAnalyticsType;
import com.example.mens_clothing_store.analytics.repository.ProductAnalyticsDao;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductAnalyticsServiceTest {

    @Mock
    private ProductAnalyticsDao analyticsDao;

    @Mock
    private ImageStorageService imageStorageService;

    private ProductAnalyticsService service;

    @BeforeEach
    void setUp() {
        service = new ProductAnalyticsService(analyticsDao, imageStorageService);
    }

    @Test
    void salesTopProductsResolvePrimaryImageToPublicUrl() {
        List<Object[]> rows = List.<Object[]>of(new Object[]{
                1L,
                "Oxford Shirt",
                3L,
                null,
                null,
                "products/shirt.jpg"
        });
        when(analyticsDao.findTopProductsBySales(null, null, 10, 0))
                .thenReturn(rows);
        when(analyticsDao.getTotalSales(null, null))
                .thenReturn(new BigDecimal("3"));
        when(analyticsDao.countTopProducts(null, null)).thenReturn(1L);
        when(imageStorageService.getImageUrl("products/shirt.jpg"))
                .thenReturn("/uploads/products/shirt.jpg");

        TopProductsPageResponse response = service.getTopProducts(
                ProductAnalyticsType.SALES,
                0,
                10,
                null,
                null
        );

        assertThat(response.content())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.productId()).isEqualTo(1L);
                    assertThat(item.productName()).isEqualTo("Oxford Shirt");
                    assertThat(item.imageUrl())
                            .isEqualTo("/uploads/products/shirt.jpg");
                    assertThat(item.soldQuantity()).isEqualTo(3L);
                    assertThat(item.revenue()).isNull();
                    assertThat(item.profit()).isNull();
                    assertThat(item.percentage()).isEqualByComparingTo("100.00");
                });
        assertThat(response.totalElements()).isEqualTo(1L);
        assertThat(response.totalPages()).isEqualTo(1);
    }

    @Test
    void profitTopProductsMapFinancialsAndImageUrl() {
        List<Object[]> rows = List.<Object[]>of(new Object[]{
                2L,
                "Wool Coat",
                2L,
                new BigDecimal("500.00"),
                new BigDecimal("200.00"),
                "products/coat.jpg"
        });
        when(analyticsDao.findTopProductsByProfit(null, null, 5, 5))
                .thenReturn(rows);
        when(analyticsDao.getTotalProfit(null, null))
                .thenReturn(new BigDecimal("200.00"));
        when(analyticsDao.countProfitProducts(null, null)).thenReturn(6L);
        when(imageStorageService.getImageUrl("products/coat.jpg"))
                .thenReturn("/uploads/products/coat.jpg");

        TopProductsPageResponse response = service.getTopProducts(
                ProductAnalyticsType.PROFIT,
                1,
                5,
                null,
                null
        );

        assertThat(response.content())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.productId()).isEqualTo(2L);
                    assertThat(item.productName()).isEqualTo("Wool Coat");
                    assertThat(item.imageUrl())
                            .isEqualTo("/uploads/products/coat.jpg");
                    assertThat(item.soldQuantity()).isEqualTo(2L);
                    assertThat(item.revenue()).isEqualByComparingTo("500.00");
                    assertThat(item.profit()).isEqualByComparingTo("200.00");
                    assertThat(item.percentage()).isEqualByComparingTo("100.00");
                });
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(5);
        assertThat(response.totalElements()).isEqualTo(6L);
        assertThat(response.totalPages()).isEqualTo(2);
    }

    @Test
    void topProductsKeepImageUrlNullWhenProductHasNoImage() {
        List<Object[]> rows = List.<Object[]>of(new Object[]{
                3L,
                "Leather Belt",
                1L,
                null,
                null,
                null
        });
        when(analyticsDao.findTopProductsBySales(null, null, 10, 0))
                .thenReturn(rows);
        when(analyticsDao.getTotalSales(null, null))
                .thenReturn(new BigDecimal("1"));
        when(analyticsDao.countTopProducts(null, null)).thenReturn(1L);

        TopProductsPageResponse response = service.getTopProducts(
                ProductAnalyticsType.SALES,
                0,
                10,
                null,
                null
        );

        assertThat(response.content())
                .singleElement()
                .satisfies(item -> assertThat(item.imageUrl()).isNull());
        verifyNoInteractions(imageStorageService);
    }

    @Test
    void financialMetricDelegatesToDaoWithInclusiveDateRange() {
        when(analyticsDao.getTotalRevenue(
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 3, 0, 0)
        )).thenReturn(new BigDecimal("100.00"));

        BigDecimal result = service.getFinancialMetric(
                FinancialAnalyticsType.REVENUE,
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2)
        );

        assertThat(result).isEqualByComparingTo("100.00");
    }

    @Test
    void topProductsRejectInvalidDateRange() {
        assertThatThrownBy(() -> service.getTopProducts(
                ProductAnalyticsType.SALES,
                0,
                10,
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 1)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Start date must not be after end date");

        verifyNoInteractions(analyticsDao, imageStorageService);
    }
}
