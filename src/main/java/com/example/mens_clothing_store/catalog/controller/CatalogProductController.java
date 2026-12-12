package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductDetailsResponse;
import com.example.mens_clothing_store.catalog.service.CatalogProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/catalog/products")
@RequiredArgsConstructor
public class CatalogProductController {

    private final CatalogProductService catalogProductService;

    @GetMapping
    public ResponseEntity<Page<CatalogProductResponse>> getCatalog(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @PageableDefault(size = 12) Pageable pageable
    ) {
        CatalogProductFilter filter = new CatalogProductFilter(
                categoryId,
                minPrice,
                maxPrice
        );

        return ResponseEntity.ok(
                catalogProductService.getCatalog(filter, pageable)
        );
    }

    @GetMapping("/{productId}")
    public ResponseEntity<ProductDetailsResponse> getProductDetails(
            @PathVariable Long productId
    ) {
        return ResponseEntity.ok(
                catalogProductService.getProductDetails(productId)
        );
    }
}