package com.example.mens_clothing_store.order.repository;

import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByUserIdAndCheckoutKey(Long userId, String checkoutKey);

    @EntityGraph(attributePaths = {"items", "items.variant", "delivery"})
    @Query("""
            SELECT o
            FROM Order o
            WHERE o.id = :orderId
              AND o.user.id = :userId
            """)
    Optional<Order> findOwnedWithDetails(
            @Param("orderId") Long orderId,
            @Param("userId") Long userId
    );

    @EntityGraph(attributePaths = {"items", "delivery"})
    Page<Order> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    boolean existsByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o
            FROM Order o
            WHERE o.id = :id
            """)
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT o.id
            FROM Order o
            WHERE o.status = :status
              AND o.paymentExpiresAt <= :now
            """)
    List<Long> findExpiredOrderIds(
            @Param("status") OrderStatus status,
            @Param("now") LocalDateTime now
    );
}
