package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CategoryChangedEvent;
import com.example.mens_clothing_store.catalog.dto.request.CategoryCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.CategoryCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.common.cache.CacheNames;
import com.example.mens_clothing_store.common.exception.CategoryNotFoundException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ApplicationEventPublisher eventPublisher;

    public CategoryService(
            CategoryRepository categoryRepository,
            ApplicationEventPublisher eventPublisher
    ) {
        this.categoryRepository = categoryRepository;
        this.eventPublisher = eventPublisher;
    }

    @Cacheable(cacheNames = CacheNames.CATEGORIES, key = "'all'")
    @Transactional(readOnly = true)
    public List<CategoryResponse> getAllCategories() {
        return categoryRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(category -> new CategoryResponse(
                        category.getId(),
                        category.getName(),
                        category.getSlug(),
                        category.getParent() == null
                                ? null
                                : category.getParent().getId(),
                        category.isActive()
                ))
                .toList();
    }

    @Transactional
    public CategoryCreateResponse createCategory(CategoryCreateRequest request) {

        categoryRepository.save(new Category(
                request.name(),
                request.slug(),
                request.parentId() == null ? null : categoryRepository
                        .findById(request.parentId()).orElseThrow(() -> new CategoryNotFoundException("Category not found")),
                null,
                true
        ));

        eventPublisher.publishEvent(new CategoryChangedEvent());

        return new CategoryCreateResponse(
                request.name(),
                request.slug(),
                request.parentId()
        );
    }
}
