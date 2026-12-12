package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.CategoryCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.CategoryCreateResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.common.exception.CategoryNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public CategoryCreateResponse createCategory(CategoryCreateRequest request) {

        categoryRepository.save(new Category(
                request.name(),
                request.slug(),
                request.parentId() == null ? null : categoryRepository
                        .findById(request.parentId()).orElseThrow(() -> new CategoryNotFoundException("Category not found")),
                null,
                true
        ));

        return new CategoryCreateResponse(
                request.name(),
                request.slug(),
                request.parentId()
        );
    }
}
