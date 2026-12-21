package com.example.mens_clothing_store.inventory.repository;

import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryReservationRepository
        extends JpaRepository<InventoryReservation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM InventoryReservation r
            WHERE r.id = :id
            """)
    Optional<InventoryReservation> findByIdForUpdate(
            @Param("id") Long id
    );

    Page<InventoryReservation> findAllByStatusOrderByCreatedAtDesc(
            ReservationStatus status, Pageable pageable
    );

    List<InventoryReservation> findAllByOrderId(Long orderId);

    List<InventoryReservation> findAllByOrderIdAndStatus(
            Long orderId,
            ReservationStatus status
    );

    @Query("""
            SELECT r.id
            FROM InventoryReservation r
            WHERE r.status = :status
              AND r.expiresAt <= :now
            """)
    List<Long> findExpiredReservationIds(
            @Param("status") ReservationStatus status,
            @Param("now") LocalDateTime now
    );
}
