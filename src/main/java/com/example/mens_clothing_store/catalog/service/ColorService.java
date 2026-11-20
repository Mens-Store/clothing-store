package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import org.springframework.stereotype.Service;

@Service
public class ColorService {

    private final ColorRepository colorRepository;

    public ColorService(ColorRepository colorRepository) {
        this.colorRepository = colorRepository;
    }

    public Color createColor(Color color) {
        return colorRepository.save(color);
    }
}
