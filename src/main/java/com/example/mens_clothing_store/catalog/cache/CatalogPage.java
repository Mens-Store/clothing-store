package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;

public record CatalogPage(
        List<CatalogProductResponse> content,
        long totalElements
) {

    public CatalogPage {
        content = content == null ? List.of() : List.copyOf(content);
    }

    public static CatalogPage from(Page<CatalogProductResponse> page) {
        return new CatalogPage(page.getContent(), page.getTotalElements());
    }

    public Page<CatalogProductResponse> toPage(Pageable pageable) {
        return new PageImpl<>(content, pageable, totalElements);
    }
}
