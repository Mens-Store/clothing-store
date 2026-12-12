package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.dto.response.CatalogProductFilter;
import com.example.mens_clothing_store.catalog.dto.response.CatalogProductResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class CatalogProductDao {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public Page<CatalogProductResponse> findProducts(
            CatalogProductFilter filter,
            Pageable pageable
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource();

        StringBuilder fromWhere = new StringBuilder("""
                FROM products p
                JOIN categories c ON c.id = p.category_id
                LEFT JOIN product_variants pv
                    ON pv.product_id = p.id
                    AND pv.is_active = TRUE
                WHERE p.is_active = TRUE
                """);

        if (filter.categoryId() != null) {
            fromWhere.append(" AND p.category_id = :categoryId ");
            params.addValue("categoryId", filter.categoryId());
        }

        StringBuilder having = new StringBuilder(" HAVING TRUE ");

        String priceExpression = "COALESCE(MIN(pv.price), p.base_price)";

        if (filter.minPrice() != null) {
            having.append(" AND ")
                    .append(priceExpression)
                    .append(" >= :minPrice ");

            params.addValue("minPrice", filter.minPrice());
        }

        if (filter.maxPrice() != null) {
            having.append(" AND ")
                    .append(priceExpression)
                    .append(" <= :maxPrice ");

            params.addValue("maxPrice", filter.maxPrice());
        }

        String groupBy = """
                GROUP BY p.id, p.name, p.base_price, c.name
                """;

        String dataSql = """
                SELECT
                    p.id,
                    p.name,
                    c.name AS category_name,
                    COALESCE(MIN(pv.price), p.base_price) AS price_from,

                    (
                        SELECT pi.storage_key
                        FROM product_images pi
                        WHERE pi.product_id = p.id
                        ORDER BY
                            pi.is_primary DESC,
                            pi.sort_order ASC,
                            pi.id ASC
                        LIMIT 1
                    ) AS primary_image
                """ + fromWhere + groupBy + having + """
                ORDER BY p.created_at DESC
                LIMIT :limit OFFSET :offset
                """;

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        List<CatalogProductResponse> content =
                jdbcTemplate.query(dataSql, params, (rs, rowNum) ->
                        new CatalogProductResponse(
                                rs.getLong("id"),
                                rs.getString("name"),
                                rs.getString("category_name"),
                                rs.getBigDecimal("price_from"),
                                rs.getString("primary_image")
                        )
                );

        String countSql = """
                SELECT COUNT(*)
                FROM (
                    SELECT p.id
                """ + fromWhere + groupBy + having + """
                ) AS filtered_products
                """;

        Long total = jdbcTemplate.queryForObject(
                countSql,
                params,
                Long.class
        );

        return new PageImpl<>(
                content,
                pageable,
                total == null ? 0 : total
        );
    }
}
