package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findAllByProductIdOrderBySortOrderAsc(Long productId);

    List<ProductImage> findAllByProduct_IdOrderBySortOrderAscIdAsc(
            Long productId
    );

    List<ProductImage> findAllByProductId(Long productId);

    @Query("""
            SELECT pi
            FROM ProductImage pi
            JOIN FETCH pi.product
            LEFT JOIN FETCH pi.productColor
            WHERE pi.product.id IN :productIds
            ORDER BY pi.sortOrder ASC, pi.id ASC
            """)
    List<ProductImage> findAllByProductIdsWithDetails(
            @Param("productIds") Collection<Long> productIds
    );
}
