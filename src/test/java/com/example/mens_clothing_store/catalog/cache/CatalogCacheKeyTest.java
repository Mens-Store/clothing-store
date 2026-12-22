package com.example.mens_clothing_store.catalog.cache;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogCacheKeyTest {

    @Test
    void forCatalogIncludesFilterPaginationAndSorting() {
        CatalogProductFilter filter = new CatalogProductFilter(
                3L,
                new BigDecimal("100.00"),
                new BigDecimal("200.50")
        );
        Sort sort = Sort.by(List.of(
                Sort.Order.desc("price"),
                Sort.Order.asc("name").ignoreCase().nullsLast()
        ));

        String key = CatalogCacheKey.forCatalog(
                filter,
                PageRequest.of(2, 10, sort)
        );

        assertThat(key).isEqualTo(
                "categoryId=3&minPrice=100&maxPrice=200.5&page=2&size=10"
                        + "&sort=price,DESC,false,NATIVE;name,ASC,true,NULLS_LAST"
        );
    }

    @Test
    void forCatalogHandlesNullValuesAndUnsortedPageable() {
        CatalogProductFilter filter = new CatalogProductFilter(null, null, null);

        String key = CatalogCacheKey.forCatalog(
                filter,
                PageRequest.of(0, 20)
        );

        assertThat(key).isEqualTo(
                "categoryId=null&minPrice=&maxPrice=&page=0&size=20&sort="
        );
    }

    @Test
    void forCatalogNormalizesEquivalentPrices() {
        PageRequest pageable = PageRequest.of(0, 20);

        String first = CatalogCacheKey.forCatalog(
                new CatalogProductFilter(
                        1L,
                        new BigDecimal("100.0"),
                        new BigDecimal("200.00")
                ),
                pageable
        );
        String second = CatalogCacheKey.forCatalog(
                new CatalogProductFilter(
                        1L,
                        new BigDecimal("100.00"),
                        new BigDecimal("200")
                ),
                pageable
        );

        assertThat(first).isEqualTo(second);
    }

    @Test
    void forCatalogProducesDifferentKeysForDifferentQueries() {
        PageRequest defaultPage = PageRequest.of(0, 20);
        CatalogProductFilter base = new CatalogProductFilter(
                1L,
                new BigDecimal("100"),
                new BigDecimal("200")
        );

        List<String> keys = List.of(
                CatalogCacheKey.forCatalog(base, defaultPage),
                CatalogCacheKey.forCatalog(
                        new CatalogProductFilter(2L, base.minPrice(), base.maxPrice()),
                        defaultPage
                ),
                CatalogCacheKey.forCatalog(
                        new CatalogProductFilter(base.categoryId(), new BigDecimal("101"), base.maxPrice()),
                        defaultPage
                ),
                CatalogCacheKey.forCatalog(
                        new CatalogProductFilter(base.categoryId(), base.minPrice(), new BigDecimal("201")),
                        defaultPage
                ),
                CatalogCacheKey.forCatalog(base, PageRequest.of(1, 20)),
                CatalogCacheKey.forCatalog(base, PageRequest.of(0, 10)),
                CatalogCacheKey.forCatalog(base, PageRequest.of(0, 20, Sort.by("name").ascending())),
                CatalogCacheKey.forCatalog(base, PageRequest.of(0, 20, Sort.by("name").descending()))
        );

        assertThat(keys).doesNotHaveDuplicates();
    }
}
