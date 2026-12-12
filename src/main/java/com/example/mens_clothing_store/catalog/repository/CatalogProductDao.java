package com.example.mens_clothing_store.catalog.repository;

import aj.org.objectweb.asm.commons.Remapper;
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

    public Page<CatalogProductResponse> findAll(
            CatalogProductFilter filter,
            Pageable pageable
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource();

        StringBuilder where = new StringBuilder("""
                WHERE p.is_active = TRUE

                  AND EXISTS (
                      SELECT 1
                      FROM product_colors pc
                      JOIN product_variants pv
                        ON pv.product_color_id = pc.id
                      WHERE pc.product_id = p.id
                        AND pv.is_active = TRUE
                  )
                """);

        // Фильтрация по категории
        if (filter.categoryId() != null) {
            where.append("""
                    AND p.category_id = :categoryId
                    """);

            params.addValue("categoryId", filter.categoryId());
        }

        // Фильтрация по диапазону цен
        if (filter.minPrice() != null || filter.maxPrice() != null) {

            where.append("""
                    AND EXISTS (
                        SELECT 1
                        FROM product_colors pc
                        JOIN product_variants pv
                          ON pv.product_color_id = pc.id
                        WHERE pc.product_id = p.id
                          AND pv.is_active = TRUE
                    """);

            if (filter.minPrice() != null) {
                where.append(" AND pv.price >= :minPrice ");
                params.addValue("minPrice", filter.minPrice());
            }

            if (filter.maxPrice() != null) {
                where.append(" AND pv.price <= :maxPrice ");
                params.addValue("maxPrice", filter.maxPrice());
            }

            where.append(")");
        }

        // Основной запрос
        String sql = """
                SELECT
                    p.id,
                    p.name,
                    c.name AS category_name,

                    (
                        SELECT MIN(pv.price)
                        FROM product_colors pc
                        JOIN product_variants pv
                          ON pv.product_color_id = pc.id
                        WHERE pc.product_id = p.id
                          AND pv.is_active = TRUE
                    ) AS price_from,

                    (
                        SELECT pi.storage_key
                        FROM product_images pi
                        WHERE pi.product_id = p.id
                        ORDER BY
                            pi.is_primary DESC,
                            (pi.product_color_id IS NULL) DESC,
                            pi.sort_order ASC,
                            pi.id ASC
                        LIMIT 1
                    ) AS primary_image

                FROM products p
                JOIN categories c
                  ON c.id = p.category_id

                """ + where + """

                ORDER BY p.created_at DESC
                LIMIT :limit OFFSET :offset
                """;

        // Запрос для подсчёта общего количества
        String countSql = """
                SELECT COUNT(*)
                FROM products p
                """ + where;

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        List<CatalogProductResponse> content = jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new CatalogProductResponse(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("category_name"),
                        rs.getBigDecimal("price_from"),
                        rs.getString("primary_image")
                )
        );

        Long total = jdbcTemplate.queryForObject(
                countSql,
                params,
                Long.class
        );

        return new PageImpl<>(
                content,
                pageable,
                total != null ? total : 0L
        );
    }
}