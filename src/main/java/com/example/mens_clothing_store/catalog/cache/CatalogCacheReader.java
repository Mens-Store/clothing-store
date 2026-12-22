package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import com.example.mens_clothing_store.catalog.repository.CatalogProductDao;
import com.example.mens_clothing_store.catalog.service.ImageStorageService;
import com.example.mens_clothing_store.common.cache.CacheNames;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CatalogCacheReader {

    private final CatalogProductDao catalogProductDao;
    private final ImageStorageService imageStorageService;

    @Cacheable(cacheNames = CacheNames.CATALOG_PRODUCTS, key = "#p0")
    public CatalogPage getPage(
            String cacheKey,
            CatalogProductFilter filter,
            Pageable pageable
    ) {
        Page<CatalogProductResponse> page = catalogProductDao.findAll(filter, pageable);

        List<CatalogProductResponse> content = page.getContent().stream()
                .map(row -> new CatalogProductResponse(
                        row.id(),
                        row.name(),
                        row.categoryName(),
                        row.priceFrom(),
                        row.primaryImage() == null
                                ? null
                                : imageStorageService.getImageUrl(row.primaryImage())
                ))
                .toList();

        return new CatalogPage(content, page.getTotalElements());
    }
}
