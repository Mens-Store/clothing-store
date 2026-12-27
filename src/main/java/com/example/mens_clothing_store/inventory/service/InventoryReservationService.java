package com.example.mens_clothing_store.inventory.service;

import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.InventoryBalanceNotFoundException;
import com.example.mens_clothing_store.common.exception.InventoryReservationNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductNotFoundException;
import com.example.mens_clothing_store.inventory.dto.request.ConsumeReservationRequest;
import com.example.mens_clothing_store.inventory.dto.request.CreateReservationRequest;
import com.example.mens_clothing_store.inventory.dto.response.InventoryReservationResponse;
import com.example.mens_clothing_store.inventory.mapper.InventoryMapper;
import com.example.mens_clothing_store.inventory.model.*;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryMovementRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class InventoryReservationService {

    private final InventoryBalanceRepository balanceRepository;
    private final InventoryReservationRepository reservationRepository;
    private final InventoryMapper inventoryMapper;
    private final InventoryMovementRepository movementRepository;
    private final EntityManager entityManager;

    public InventoryReservationService(
            InventoryBalanceRepository balanceRepository,
            InventoryReservationRepository reservationRepository,
            InventoryMapper inventoryMapper,
            InventoryMovementRepository movementRepository,
            EntityManager entityManager
    ) {
        this.balanceRepository = balanceRepository;
        this.reservationRepository = reservationRepository;
        this.inventoryMapper = inventoryMapper;
        this.movementRepository = movementRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public InventoryReservationResponse createReservation(
            CreateReservationRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(
                request.variantId()
        );

        balance.reserve(request.quantity());

        InventoryReservation reservation = new InventoryReservation(
                balance.getVariant(),
                request.orderId(),
                request.quantity(),
                request.expiresAt()
        );

        InventoryReservation savedReservation =
                reservationRepository.save(reservation);

        return inventoryMapper.toReservationResponse(savedReservation);
    }

    @Transactional
    public void releaseReservation(Long reservationId) {

        InventoryReservation reservation =
                getReservationForUpdate(reservationId);

        // Release is idempotent: the reservation may already have been
        // expired/released/consumed by another flow (for example the inventory
        // expiration scheduler racing with order cancellation). In that case
        // the stock was already settled and there is nothing left to release.
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            return;
        }

        InventoryBalance balance = getBalanceForUpdate(
                reservation.getVariant().getId()
        );

        reservation.release();

        balance.releaseReservation(reservation.getQuantity());
    }

    @Transactional
    public void expireExpiredReservations() {

        LocalDateTime now = LocalDateTime.now();

        List<Long> expiredIds =
                reservationRepository.findExpiredReservationIds(
                        ReservationStatus.ACTIVE,
                        now
                );

        for (Long reservationId : expiredIds) {

            InventoryReservation reservation =
                    getReservationForUpdate(reservationId);

            if (reservation.getStatus() != ReservationStatus.ACTIVE
                    || reservation.getExpiresAt().isAfter(now)) {
                continue;
            }

            InventoryBalance balance = getBalanceForUpdate(
                    reservation.getVariant().getId()
            );

            reservation.expire(now);

            balance.releaseReservation(reservation.getQuantity());
        }
    }

    @Transactional(readOnly = true)
    public PagedModel<InventoryReservationResponse> getReservations(
            ReservationStatus status,
            Pageable pageable
    ) {
        Page<InventoryReservationResponse> responsePage = reservationRepository
                .findAllByStatusOrderByCreatedAtDesc(status, pageable)
                .map(inventoryMapper::toReservationResponse);

        return new PagedModel<>(responsePage);
    }


    @Transactional
    public void consumeReservation(
            Long reservationId,
            ConsumeReservationRequest request
    ) {
        InventoryReservation reservation =
                getReservationForUpdate(reservationId);

        LocalDateTime now = LocalDateTime.now();

        InventoryBalance balance = getBalanceForUpdate(
                reservation.getVariant().getId()
        );

        reservation.consume(now);

        balance.consumeReservation(reservation.getQuantity());

        BigDecimal actualSalePrice = request.salePrice() != null
                ? request.salePrice()
                : balance.getVariant().getPrice();

        BigDecimal actualCostPrice = balance.getCostPrice();

        InventoryMovement movement = new InventoryMovement(
                balance.getVariant(),
                InventoryMovementType.SALE,
                reservation.getQuantity(),
                "Sale from reservation",
                reservation.getOrderId(),
                actualSalePrice,
                actualCostPrice,
                now
        );

        movementRepository.save(movement);
    }

    private InventoryBalance getBalanceForUpdate(Long variantId) {
        InventoryBalance balance = balanceRepository
                .findByVariantIdForUpdate(variantId)
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );

        // A cart query may have already loaded this balance into the current
        // persistence context. Refresh it while holding the row lock so stock
        // decisions are made on the committed state, not on a cached snapshot.
        entityManager.refresh(balance, LockModeType.PESSIMISTIC_WRITE);

        return balance;
    }

    private InventoryReservation getReservationForUpdate(Long id) {
        return reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new InventoryReservationNotFoundException(
                                "Reservation not found"
                        )
                );
    }
}