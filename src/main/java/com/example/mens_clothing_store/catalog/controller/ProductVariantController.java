package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.service.ProductVariantService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/variants")
public class ProductVariantController {

    private final ProductVariantService variantService;

    public ProductVariantController(ProductVariantService variantService) {
        this.variantService = variantService;
    }

    @PostMapping("/{productId}")
    public ProductVariantResponse createVariant(
            @PathVariable(name = "productId") Long productId,
            @RequestBody ProductVariantCreateRequest request
    ) {
        return variantService.createVariant(productId, request);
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
            @Valid @RequestBody ProductVariantCreateRequest changedVariant
    ) {
        return ResponseEntity.ok(
                variantService.updateVariant(variantId, changedVariant)
        );
    }

    @DeleteMapping("/{variantId}")
    public ResponseEntity<Void> deleteVariantById(
            @PathVariable Long variantId
    ) {
        variantService.deleteVariantById(variantId);

        return ResponseEntity.noContent().build();
    }
}
