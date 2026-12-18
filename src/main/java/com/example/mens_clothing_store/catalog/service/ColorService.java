package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.ColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ColorCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.ColorResponse;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ColorService {

    private final ColorRepository colorRepository;

    public ColorService(ColorRepository colorRepository) {
        this.colorRepository = colorRepository;
    }

    @Transactional(readOnly = true)
    public List<ColorResponse> getAllColors() {
        return colorRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(color -> new ColorResponse(
                        color.getId(),
                        color.getName(),
                        color.getCode(),
                        color.getHexCode()
                ))
                .toList();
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
