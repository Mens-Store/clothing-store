package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findAllByProductIdOrderBySortOrderAsc(Long productId);

    List<ProductImage> findAllByProduct_IdOrderBySortOrderAscIdAsc(
            Long productId
    );

    List<ProductImage> findAllByProductId(Long productId);
}
