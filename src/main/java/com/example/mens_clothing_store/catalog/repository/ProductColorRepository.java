package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductColor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ProductColorRepository extends JpaRepository<ProductColor, Long> {

    Optional<ProductColor> findByIdAndProductId(
            Long id,
            Long productId
    );

    @Query("""
        SELECT pc
        FROM ProductColor pc
        JOIN FETCH pc.color
        WHERE pc.product.id = :productId
        """)
    List<ProductColor> findAllByProductIdWithColor(Long productId);

}
