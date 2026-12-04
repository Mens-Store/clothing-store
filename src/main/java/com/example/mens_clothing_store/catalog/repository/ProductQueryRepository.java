package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.dto.response.ProductImageResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ProductQueryRepository {

    private final JdbcTemplate jdbcTemplate;

    public List<ProductVariantResponse> findVariants(Long productId) {
        String sql = """
                SELECT
                    pv.id,
                    pv.sku,
                    c.name AS color_name,
                    s.name AS size_name,
                    pv.price,
                    COALESCE(ib.stock_quantity, 0) AS stock_quantity
                FROM product_variants pv
                JOIN colors c ON c.id = pv.color_id
                JOIN sizes s ON s.id = pv.size_id
                LEFT JOIN inventory_balances ib ON ib.variant_id = pv.id
                WHERE pv.product_id = ?
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) ->
                new ProductVariantResponse(
                        rs.getLong("id"),
                        rs.getString("sku"),
                        rs.getString("color_name"),
                        rs.getString("size_name"),
                        rs.getBigDecimal("price"),
                        rs.getInt("stock_quantity")
                ), productId);
    }

    public Optional<ProductResponse> findProduct(Long productId) {
        String sql = """
                SELECT
                    p.id,
                    p.name,
                    p.description,
                    c.name AS category_name,
                    p.base_price,
                    p.is_active
                FROM products p
                JOIN categories c ON c.id = p.category_id
                WHERE p.id = ?
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) ->
                new ProductResponse(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getString("category_name"),
                        rs.getBigDecimal("base_price"),
                        rs.getBoolean("is_active"),
                        findVariants(productId),
                        findImages(productId)
                ), productId).stream().findFirst();
    }

    private List<ProductImageResponse> findImages(Long productId) {
        String sql = """
                SELECT id, storage_key, sort_order, is_primary
                FROM product_images
                WHERE product_id = ?
                ORDER BY sort_order
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) ->
                new ProductImageResponse(
                        rs.getLong("id"),
                        rs.getString("storage_key"),
                        rs.getInt("sort_order"),
                        rs.getBoolean("is_primary")
                ), productId);
    }
}