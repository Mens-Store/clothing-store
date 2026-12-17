package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {


    @Query("""
        SELECT DISTINCT pv
        FROM ProductVariant pv
        JOIN FETCH pv.productColor pc
        JOIN FETCH pc.color
        JOIN FETCH pc.product
        JOIN FETCH pv.size
        LEFT JOIN FETCH pv.inventoryBalance
        WHERE pc.product.id = :productId
          AND pv.active = TRUE
        ORDER BY pc.color.id, pv.size.sortOrder, pv.id
        """)
    List<ProductVariant> findActiveVariantsWithDetails(
            @Param("productId") Long productId
    );

    @Query("""
        SELECT pv
        FROM ProductVariant pv
        JOIN FETCH pv.productColor pc
        JOIN FETCH pc.color
        JOIN FETCH pv.size
        LEFT JOIN FETCH pv.inventoryBalance
        WHERE pc.product.id = :productId
          AND pv.active = TRUE
        ORDER BY pc.id, pv.size.sortOrder
        """)
    List<ProductVariant> findActiveByProductId(Long productId);


    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(@NotBlank @Size(max = 50) String sku, Long variantId);

    boolean existsByProductColorIdAndSizeId(
            Long productColorId,
            Long sizeId
    );

    Optional<ProductVariant> findByIdAndProductColorId(
            Long id,
            Long productColorId
    );

    @Query("""
        SELECT pv
        FROM ProductVariant pv
        JOIN FETCH pv.productColor pc
        JOIN FETCH pc.color
        JOIN FETCH pc.product
        JOIN FETCH pv.size
        LEFT JOIN FETCH pv.inventoryBalance
        WHERE pv.id = :variantId
        """)
    Optional<ProductVariant> findByIdWithDetails(
            @Param("variantId") Long variantId
    );

}
