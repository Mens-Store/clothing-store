package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.SizeCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.SizeCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.SizeResponse;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SizeService {

    private final SizeRepository sizeRepository;

    public SizeService(SizeRepository sizeRepository) {
        this.sizeRepository = sizeRepository;
    }

    @Transactional(readOnly = true)
    public List<SizeResponse> getAllSizes() {
        return sizeRepository.findAllByOrderBySortOrderAsc()
                .stream()
                .map(size -> new SizeResponse(
                        size.getId(),
                        size.getName(),
                        size.getSortOrder()
                ))
                .toList();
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
