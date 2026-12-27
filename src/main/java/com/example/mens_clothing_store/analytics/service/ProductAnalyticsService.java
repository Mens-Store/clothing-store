package com.example.mens_clothing_store.analytics.service;

import com.example.mens_clothing_store.analytics.dto.TopProductResponse;
import com.example.mens_clothing_store.analytics.dto.TopProductsPageResponse;
import com.example.mens_clothing_store.analytics.model.FinancialAnalyticsType;
import com.example.mens_clothing_store.analytics.model.ProductAnalyticsType;
import com.example.mens_clothing_store.analytics.repository.ProductAnalyticsDao;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ProductAnalyticsService {

    private final ProductAnalyticsDao analyticsDao;
    private final ImageStorageService imageStorageService;

    public ProductAnalyticsService(
            ProductAnalyticsDao analyticsDao,
            ImageStorageService imageStorageService
    ) {
        this.analyticsDao = analyticsDao;
        this.imageStorageService = imageStorageService;
    }

    @Transactional(readOnly = true)
    public BigDecimal getFinancialMetric(
            FinancialAnalyticsType type,
            LocalDate from,
            LocalDate to
    ) {
        validateDateRange(from, to);

        LocalDateTime startDate = from != null
                ? from.atStartOfDay()
                : null;

        LocalDateTime endDate = to != null
                ? to.plusDays(1).atStartOfDay()
                : null;

        return switch (type) {
            case REVENUE ->
                    analyticsDao.getTotalRevenue(startDate, endDate);

            case GROSS_PROFIT ->
                    analyticsDao.getTotalGrossProfit(startDate, endDate);
        };
    }

    @Transactional(readOnly = true)
    public TopProductsPageResponse getTopProducts(
            ProductAnalyticsType type,
            int page,
            int size,
            LocalDate from,
            LocalDate to
    ) {
        validateParameters(page, size, from, to);

        LocalDateTime startDate = from != null
                ? from.atStartOfDay()
                : null;


        LocalDateTime endDate = to != null
                ? to.plusDays(1).atStartOfDay()
                : null;

        int offset = page * size;

        List<Object[]> rows;
        BigDecimal totalValue;

        if (type == ProductAnalyticsType.SALES) {
            rows = analyticsDao.findTopProductsBySales(
                    startDate, endDate, size, offset
            );

            totalValue = analyticsDao.getTotalSales(
                    startDate, endDate
            );
        } else {
            rows = analyticsDao.findTopProductsByProfit(
                    startDate, endDate, size, offset
            );

            totalValue = analyticsDao.getTotalProfit(
                    startDate, endDate
            );
        }

        long totalElements = type == ProductAnalyticsType.PROFIT
                ? analyticsDao.countProfitProducts(startDate, endDate)
                : analyticsDao.countTopProducts(startDate, endDate);

        List<TopProductResponse> content = rows.stream()
                .map(row -> mapToResponse(row, type, totalValue))
                .toList();

        int totalPages = totalElements == 0
                ? 0
                : (int) Math.ceil((double) totalElements / size);

        return new TopProductsPageResponse(
                content,
                page,
                size,
                totalElements,
                totalPages,
                totalValue
        );
    }

    private TopProductResponse mapToResponse(
            Object[] row,
            ProductAnalyticsType type,
            BigDecimal totalValue
    ) {
        Long productId = ((Number) row[0]).longValue();

        String productName = (String) row[1];

        Long soldQuantity = ((Number) row[2]).longValue();

        BigDecimal revenue = row[3] != null
                ? new BigDecimal(row[3].toString())
                : null;

        BigDecimal profit = row[4] != null
                ? new BigDecimal(row[4].toString())
                : null;

        String imageStorageKey = row[5] != null
                ? row[5].toString()
                : null;

        String imageUrl = imageStorageKey != null
                ? imageStorageService.getImageUrl(imageStorageKey)
                : null;

        BigDecimal value = type == ProductAnalyticsType.SALES
                ? BigDecimal.valueOf(soldQuantity)
                : profit;

        BigDecimal percentage = BigDecimal.ZERO;

        if (totalValue != null
                && totalValue.compareTo(BigDecimal.ZERO) > 0
                && value != null) {

            percentage = value
                    .multiply(BigDecimal.valueOf(100))
                    .divide(totalValue, 2, RoundingMode.HALF_UP);
        }

        return new TopProductResponse(
                productId,
                productName,
                imageUrl,
                soldQuantity,
                revenue,
                profit,
                percentage
        );
    }

    private void validateParameters(
            int page,
            int size,
            LocalDate from,
            LocalDate to
    ) {
        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page must be greater than or equal to 0"
            );
        }

        if (size <= 0 || size > 100) {
            throw new IllegalArgumentException(
                    "Size must be between 1 and 100"
            );
        }

        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "Start date must not be after end date"
            );
        }
    }

    private void validateDateRange(
            LocalDate from,
            LocalDate to
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "Start date must not be after end date"
            );
        }
    }
}