package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.stream.Collectors;

public final class CatalogCacheKey {

    private CatalogCacheKey() {
    }

    public static String forCatalog(CatalogProductFilter filter, Pageable pageable) {
        return "categoryId=" + filter.categoryId()
                + "&minPrice=" + normalizePrice(filter.minPrice())
                + "&maxPrice=" + normalizePrice(filter.maxPrice())
                + "&page=" + pageable.getPageNumber()
                + "&size=" + pageable.getPageSize()
                + "&sort=" + sortKey(pageable.getSort());
    }

    private static String normalizePrice(BigDecimal price) {
        return price == null ? "" : price.stripTrailingZeros().toPlainString();
    }

    private static String sortKey(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return "";
        }

        return sort.stream()
                .map(order -> order.getProperty()
                        + "," + order.getDirection().name()
                        + "," + order.isIgnoreCase()
                        + "," + order.getNullHandling().name())
                .collect(Collectors.joining(";"));
    }
}
