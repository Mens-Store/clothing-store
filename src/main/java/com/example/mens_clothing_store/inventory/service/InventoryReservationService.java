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
    private final ProductRepository productRepository;

    public InventoryReservationService(
            InventoryBalanceRepository balanceRepository,
            InventoryReservationRepository reservationRepository,
            InventoryMapper inventoryMapper,
            InventoryMovementRepository movementRepository, ProductRepository productRepository
    ) {
        this.balanceRepository = balanceRepository;
        this.reservationRepository = reservationRepository;
        this.inventoryMapper = inventoryMapper;
        this.movementRepository = movementRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public InventoryReservationResponse createReservation(
            CreateReservationRequest request
    ) {
        InventoryBalance balance = balanceRepository
                .findByVariantIdForUpdate(request.variantId())
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );

        if (balance.getAvailableQuantity() < request.quantity()) {
            throw new InsufficientStockException(
                    "Not enough available stock"
            );
        }

        InventoryReservation reservation = new InventoryReservation();

        reservation.setVariant(balance.getVariant());
        reservation.setOrderId(request.orderId());
        reservation.setQuantity(request.quantity());
        reservation.setStatus(ReservationStatus.ACTIVE);
        reservation.setExpiresAt(request.expiresAt());
        reservation.setCreatedAt(LocalDateTime.now());

        balance.setReservedQuantity(
                balance.getReservedQuantity() + request.quantity()
        );

        InventoryReservation savedReservation =
                reservationRepository.save(reservation);

        return inventoryMapper.toReservationResponse(savedReservation);
    }

    @Transactional
    public void releaseReservation(Long reservationId) {

        InventoryReservation reservation = getReservationForUpdate(
                reservationId
        );

        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Reservation is not active"
            );
        }

        InventoryBalance balance = balanceRepository
                .findByVariantIdForUpdate(
                        reservation.getVariant().getId()
                )
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );

        balance.setReservedQuantity(
                balance.getReservedQuantity() - reservation.getQuantity()
        );

        reservation.setStatus(ReservationStatus.RELEASED);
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

            InventoryBalance balance = balanceRepository
                    .findByVariantIdForUpdate(
                            reservation.getVariant().getId()
                    )
                    .orElseThrow(() ->
                            new InventoryBalanceNotFoundException(
                                    "Inventory balance not found"
                            )
                    );

            balance.setReservedQuantity(
                    balance.getReservedQuantity() - reservation.getQuantity()
            );

            reservation.setStatus(ReservationStatus.EXPIRED);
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

    private InventoryReservation getReservationForUpdate(Long id) {

        return reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new InventoryReservationNotFoundException(
                                "Reservation not found"
                        )
                );
    }

    @Transactional
    public void consumeReservation(Long reservationId, ConsumeReservationRequest reservationRequest) {

        InventoryReservation reservation = getReservationForUpdate(reservationId);

        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new IllegalStateException("Reservation is not active");
        }

        if (reservation.getExpiresAt() != null
                && reservation.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalStateException("Reservation has expired");
        }

        InventoryBalance balance = balanceRepository
                .findByVariantIdForUpdate(reservation.getVariant().getId())
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );

        int quantity = reservation.getQuantity();

        if (balance.getStockQuantity() < quantity) {
            throw new IllegalStateException("Not enough stock to consume reservation");
        }

        if (balance.getReservedQuantity() < quantity) {
            throw new IllegalStateException("Not enough reserved quantity");
        }

        Product product = productRepository
                .findById(balance.getVariant().getProduct().getId())
                .orElseThrow(() ->
                        new ProductNotFoundException("Product not found")
                );
        
        BigDecimal actualSalePrice = reservationRequest.salePrice() != null
                ? reservationRequest.salePrice()
                : product.getBasePrice();

        BigDecimal actualCostPrice = balance.getCostPrice();

        balance.setReservedQuantity(
                balance.getReservedQuantity() - quantity
        );

        balance.setStockQuantity(
                balance.getStockQuantity() - quantity
        );

        reservation.setStatus(ReservationStatus.CONSUMED);

        InventoryMovement movement = new InventoryMovement();

        movement.setVariant(reservation.getVariant());
        movement.setMovementType(InventoryMovementType.SALE);
        movement.setQuantity(quantity);
        movement.setReason("Sale from reservation");
        movement.setOrderId(reservation.getOrderId());
        movement.setSalePrice(actualSalePrice);
        movement.setCostPrice(actualCostPrice);
        movement.setCreatedAt(LocalDateTime.now());

        movementRepository.save(movement);
    }
}
