package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.request.ColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ColorCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.ColorResponse;
import com.example.mens_clothing_store.catalog.service.ColorService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/colors")
public class ColorController {

    private final ColorService colorService;

    public ColorController(ColorService colorService) {
        this.colorService = colorService;
    }

    @GetMapping
    public ResponseEntity<List<ColorResponse>> getAllColors() {
        return ResponseEntity.ok(colorService.getAllColors());
    }

    @PostMapping
    public ResponseEntity<ColorCreateResponse> createColor(
            @Valid @RequestBody ColorCreateRequest request
    ) {
        ColorCreateResponse createdColor = colorService.createColor(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(createdColor);
    }
}
