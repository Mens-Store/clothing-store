package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.service.ColorService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/colors")
public class ColorController {

    private final ColorService colorService;

    public ColorController(ColorService colorService) {
        this.colorService = colorService;
    }

    @PostMapping
    public ResponseEntity<Color> createColor(
            @RequestBody Color color
    ) {
        Color createdColor = colorService.createColor(color);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(createdColor);
    }
}
