package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.ProductColor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductColorRepository extends JpaRepository<ProductColor, Long> {

    Optional<ProductColor> findByIdAndProductId(
            Long id,
            Long productId
    );

}
