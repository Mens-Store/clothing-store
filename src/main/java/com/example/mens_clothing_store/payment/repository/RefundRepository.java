package com.example.mens_clothing_store.payment.repository;

import com.example.mens_clothing_store.payment.model.Refund;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefundRepository extends JpaRepository<Refund, Long> {

    Optional<Refund> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM Refund r
            WHERE r.id = :id
            """)
    Optional<Refund> findByIdForUpdate(@Param("id") Long id);

    List<Refund> findAllByPaymentIdOrderByIdDesc(Long paymentId);

    List<Refund> findAllByStatus(RefundStatus status);
}
