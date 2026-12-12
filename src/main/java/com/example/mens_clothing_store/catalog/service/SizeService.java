package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.SizeCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.SizeCreateResponse;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import org.springframework.stereotype.Service;

@Service
public class SizeService {

    private final SizeRepository sizeRepository;

    public SizeService(SizeRepository sizeRepository) {
        this.sizeRepository = sizeRepository;
    }

    public SizeCreateResponse createSize(SizeCreateRequest request) {

        sizeRepository.save(new Size(
                request.name(),
                request.sortOrder()
        ));

        return new SizeCreateResponse(
                request.name(),
                request.sortOrder()
        );
    }
}
