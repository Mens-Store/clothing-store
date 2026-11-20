package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {
    boolean existsBySku(String sku);

    boolean existsByProductIdAndColorIdAndSizeId(
            Long productId,
            Long colorId,
            Long sizeId
    );
}
