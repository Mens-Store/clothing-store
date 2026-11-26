package com.example.mens_clothing_store.inventory.repository;

import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;


@Repository
public interface InventoryBalanceRepository extends JpaRepository<InventoryBalance, Long> {
    Optional<InventoryBalance> findByVariantId(Long variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b
            FROM InventoryBalance b
            WHERE b.variant.id = :variantId
            """)
    Optional<InventoryBalance> findByVariantIdForUpdate(
            @Param("variantId") Long variantId
    );
}
