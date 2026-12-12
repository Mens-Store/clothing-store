package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.ColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ColorCreateResponse;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import org.springframework.stereotype.Service;

@Service
public class ColorService {

    private final ColorRepository colorRepository;

    public ColorService(ColorRepository colorRepository) {
        this.colorRepository = colorRepository;
    }

    public ColorCreateResponse createColor(ColorCreateRequest request) {

        colorRepository.save(new Color(
                request.name(),
                request.code(),
                request.hexCode()
        ));

        return new ColorCreateResponse(
                request.name(),
                request.code(),
                request.hexCode()
        );
    }
}
