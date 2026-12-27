package com.example.mens_clothing_store.analytics.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;


@Repository
public class ProductAnalyticsDao {

    private final EntityManager em;

    public ProductAnalyticsDao(EntityManager em) {
        this.em = em;
    }

    public BigDecimal getTotalRevenue(
            LocalDateTime from,
            LocalDateTime to
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT COALESCE(
                    SUM(im.quantity * im.sale_price), 0
                )
                FROM inventory_movements im
                WHERE im.movement_type = 'SALE'
                  AND im.order_id IS NOT NULL
                  AND im.sale_price IS NOT NULL
                  %s
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);
        setDateParameters(query, from, to);

        return new BigDecimal(query.getSingleResult().toString());
    }

    public BigDecimal getTotalGrossProfit(
            LocalDateTime from,
            LocalDateTime to
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT COALESCE(
                    SUM(im.quantity * (im.sale_price - im.cost_price)), 0
                )
                FROM inventory_movements im
                WHERE im.movement_type = 'SALE'
                  AND im.order_id IS NOT NULL
                  AND im.sale_price IS NOT NULL
                  AND im.cost_price IS NOT NULL
                  %s
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);
        setDateParameters(query, from, to);

        return new BigDecimal(query.getSingleResult().toString());
    }

    public List<Object[]> findTopProductsBySales(
            LocalDateTime from,
            LocalDateTime to,
            int size,
            int offset
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT
                    p.id,
                    p.name,
                    SUM(im.quantity) AS sold_quantity,
                    NULL AS revenue,
                    NULL AS profit,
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
                    ) AS image_storage_key
                FROM inventory_movements im
                JOIN product_variants pv
                    ON pv.id = im.variant_id
                JOIN product_colors pc
                    ON pc.id = pv.product_color_id
                JOIN products p
                    ON p.id = pc.product_id
                WHERE im.movement_type = 'SALE'
                  AND im.order_id IS NOT NULL
                  %s
                GROUP BY p.id, p.name
                ORDER BY sold_quantity DESC, p.id
                LIMIT :size OFFSET :offset
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);

        setDateParameters(query, from, to);

        query.setParameter("size", size);
        query.setParameter("offset", offset);

        return query.getResultList();
    }

    public List<Object[]> findTopProductsByProfit(
            LocalDateTime from,
            LocalDateTime to,
            int size,
            int offset
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT
                    p.id,
                    p.name,
                    SUM(im.quantity) AS sold_quantity,
                    SUM(im.quantity * im.sale_price) AS revenue,
                    SUM(
                        im.quantity * (im.sale_price - im.cost_price)
                    ) AS profit,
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
                    ) AS image_storage_key
                FROM inventory_movements im
                JOIN product_variants pv
                    ON pv.id = im.variant_id
                JOIN product_colors pc
                    ON pc.id = pv.product_color_id
                JOIN products p
                    ON p.id = pc.product_id
                WHERE im.movement_type = 'SALE'
                  AND im.order_id IS NOT NULL
                  AND im.sale_price IS NOT NULL
                  AND im.cost_price IS NOT NULL
                  %s
                GROUP BY p.id, p.name
                ORDER BY profit DESC, p.id
                LIMIT :size OFFSET :offset
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);

        setDateParameters(query, from, to);

        query.setParameter("size", size);
        query.setParameter("offset", offset);

        return query.getResultList();
    }

    public long countTopProducts(
            LocalDateTime from,
            LocalDateTime to
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT COUNT(*)
                FROM (
                    SELECT p.id
                    FROM inventory_movements im
                    JOIN product_variants pv
                        ON pv.id = im.variant_id
                    JOIN product_colors pc
                        ON pc.id = pv.product_color_id
                    JOIN products p
                        ON p.id = pc.product_id
                    WHERE im.movement_type = 'SALE'
                      AND im.order_id IS NOT NULL
                      %s
                    GROUP BY p.id
                ) ranked_products
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);

        setDateParameters(query, from, to);

        return ((Number) query.getSingleResult()).longValue();
    }

    public long countProfitProducts(
            LocalDateTime from,
            LocalDateTime to
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT COUNT(*)
                FROM (
                    SELECT p.id
                    FROM inventory_movements im
                    JOIN product_variants pv
                        ON pv.id = im.variant_id
                    JOIN product_colors pc
                        ON pc.id = pv.product_color_id
                    JOIN products p
                        ON p.id = pc.product_id
                    WHERE im.movement_type = 'SALE'
                      AND im.order_id IS NOT NULL
                      AND im.sale_price IS NOT NULL
                      AND im.cost_price IS NOT NULL
                      %s
                    GROUP BY p.id
                ) ranked_products
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);

        setDateParameters(query, from, to);

        return ((Number) query.getSingleResult()).longValue();
    }

    public BigDecimal getTotalSales(
            LocalDateTime from,
            LocalDateTime to
    ) {
        String dateConditions = buildDateConditions(from, to);

        String sql = """
                SELECT COALESCE(SUM(im.quantity), 0)
                FROM inventory_movements im
                WHERE im.movement_type = 'SALE'
                  AND im.order_id IS NOT NULL
                  %s
                """.formatted(dateConditions);

        Query query = em.createNativeQuery(sql);

        setDateParameters(query, from, to);

        return new BigDecimal(query.getSingleResult().toString());
    }

    public BigDecimal getTotalProfit(
            LocalDateTime from,
            LocalDateTime to
    ) {
        return getTotalGrossProfit(from, to);
    }

    private String buildDateConditions(
            LocalDateTime from,
            LocalDateTime to
    ) {
        StringBuilder conditions = new StringBuilder();

        if (from != null) {
            conditions.append(" AND im.created_at >= :from ");
        }

        if (to != null) {
            conditions.append(" AND im.created_at < :to ");
        }

        return conditions.toString();
    }

    private void setDateParameters(
            Query query,
            LocalDateTime from,
            LocalDateTime to
    ) {
        if (from != null) {
            query.setParameter("from", from);
        }

        if (to != null) {
            query.setParameter("to", to);
        }
    }
}
