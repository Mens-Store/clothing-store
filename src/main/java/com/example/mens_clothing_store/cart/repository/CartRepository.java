package com.example.mens_clothing_store.cart.repository;

import com.example.mens_clothing_store.cart.model.Cart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CartRepository extends JpaRepository<Cart, Long> {

    @Query("""
            SELECT c
            FROM Cart c
            LEFT JOIN FETCH c.items i
            LEFT JOIN FETCH i.variant v
            LEFT JOIN FETCH v.productColor pc
            LEFT JOIN FETCH pc.color
            LEFT JOIN FETCH pc.product
            LEFT JOIN FETCH v.size
            LEFT JOIN FETCH v.inventoryBalance
            WHERE c.user.id = :userId
            """)
    Optional<Cart> findByUserIdWithItems(@Param("userId") Long userId);
}
