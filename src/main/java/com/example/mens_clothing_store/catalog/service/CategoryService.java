package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import org.springframework.stereotype.Service;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public Category createCategory(Category category) {
        return categoryRepository.save(category);
    }
}
