package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.request.SizeCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.SizeCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.SizeResponse;
import com.example.mens_clothing_store.catalog.service.SizeService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/sizes")
public class SizeController {

    private final SizeService sizeService;

    public SizeController(SizeService sizeService) {
        this.sizeService = sizeService;
    }

    @GetMapping
    public ResponseEntity<List<SizeResponse>> getAllSizes() {
        return ResponseEntity.ok(sizeService.getAllSizes());
    }

    @PostMapping
    public SizeCreateResponse createSize(
            @Valid @RequestBody SizeCreateRequest request
    ) {
        return sizeService.createSize(request);
    }
}
