package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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

    boolean existsBySkuAndIdNot(@NotBlank @Size(max = 50) String sku, Long variantId);

    boolean existsByProductIdAndColorIdAndSizeIdAndIdNot(Long id, @NotNull @Positive Long aLong, @NotNull @Positive Long aLong1, Long variantId);
}
