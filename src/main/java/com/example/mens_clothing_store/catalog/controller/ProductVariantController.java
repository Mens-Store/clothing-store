package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.service.ProductVariantService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/product-colors/{productColorId}/variants")
public class ProductVariantController {

    private final ProductVariantService variantService;

    public ProductVariantController(ProductVariantService variantService) {
        this.variantService = variantService;
    }

    @PostMapping
    public ResponseEntity<ProductVariantResponse> createVariant(
            @PathVariable Long productColorId,
            @RequestBody @Valid ProductVariantCreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(variantService.createVariant(productColorId, request));
    }

    @GetMapping
    public ResponseEntity<PagedModel<ProductVariantResponse>> getAllVariants(
            @PageableDefault(size = 20) Pageable pageable
            ) {
        return ResponseEntity.ok(variantService.getAllVariants(pageable));
    }

    @GetMapping("/{variantId}")
    public ResponseEntity<ProductVariantResponse> getVariantById(
            @PathVariable Long variantId
    ) {
        return ResponseEntity.ok(
                variantService.getVariantById(variantId)
        );
    }

    @PutMapping("/{variantId}")
    public ResponseEntity<ProductVariantResponse> updateVariant(
            @PathVariable Long variantId,
            @Valid @RequestBody ProductVariantUpdateRequest changedVariant
    ) {
        return ResponseEntity.ok(
                variantService.updateVariant(variantId, changedVariant)
        );
    }
}
