package com.example.mens_clothing_store.analytics.controller;

import com.example.mens_clothing_store.analytics.dto.TopProductsPageResponse;
import com.example.mens_clothing_store.analytics.model.FinancialAnalyticsType;
import com.example.mens_clothing_store.analytics.model.ProductAnalyticsType;
import com.example.mens_clothing_store.analytics.service.ProductAnalyticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/analytics")
public class ProductAnalyticsController {

    private final ProductAnalyticsService analyticsService;

    public ProductAnalyticsController(
            ProductAnalyticsService analyticsService
    ) {
        this.analyticsService = analyticsService;
    }

    @PreAuthorize("hasRole('ADMIN') or #type.name() == 'SALES'")
    @GetMapping("/top-products")
    public TopProductsPageResponse getTopProducts(
            @RequestParam ProductAnalyticsType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "3") int size,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to
    ) {
        return analyticsService.getTopProducts(
                type, page, size, from, to
        );
    }
    @GetMapping("/financial")
    public ResponseEntity<BigDecimal> getFinancialMetric(
            @RequestParam FinancialAnalyticsType type,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to
    ) {
        return ResponseEntity.ok(
                analyticsService.getFinancialMetric(type, from, to)
        );
    }
}
