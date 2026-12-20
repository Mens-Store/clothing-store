package com.example.mens_clothing_store.payment.repository;

import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    Optional<Payment> findByExternalPaymentId(String externalPaymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.id = :id
            """)
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    Optional<Payment> findFirstByOrderIdAndStatusOrderByIdDesc(
            Long orderId,
            PaymentStatus status
    );

    Optional<Payment> findFirstByOrderIdOrderByIdDesc(Long orderId);

    Optional<Payment> findFirstByOrderIdAndStatusInOrderByIdDesc(
            Long orderId,
            Collection<PaymentStatus> statuses
    );

    List<Payment> findAllByOrderIdAndStatus(Long orderId, PaymentStatus status);

    long countByOrderId(Long orderId);
}
