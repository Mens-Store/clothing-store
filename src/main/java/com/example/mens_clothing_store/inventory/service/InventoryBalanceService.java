package com.example.mens_clothing_store.inventory.service;

import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.InventoryBalanceNotFoundException;
import com.example.mens_clothing_store.inventory.dao.InventoryBalanceSearchDao;
import com.example.mens_clothing_store.inventory.dto.request.InventoryAdjustmentRequest;
import com.example.mens_clothing_store.inventory.dto.request.InventoryOperationRequest;
import com.example.mens_clothing_store.inventory.dto.request.UpdateLowStockThresholdRequest;
import com.example.mens_clothing_store.inventory.dto.response.InventoryBalanceResponse;
import com.example.mens_clothing_store.inventory.mapper.InventoryMapper;
import com.example.mens_clothing_store.inventory.model.InventoryAdjustmentDirection;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryMovementRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class InventoryBalanceService {

    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceSearchDao searchDao;
    private final InventoryMapper inventoryMapper;

    public InventoryBalanceService(
            InventoryBalanceRepository balanceRepository,
            InventoryMovementRepository movementRepository,
            InventoryBalanceSearchDao searchDao,
            InventoryMapper inventoryMapper
    ) {
        this.balanceRepository = balanceRepository;
        this.movementRepository = movementRepository;
        this.searchDao = searchDao;
        this.inventoryMapper = inventoryMapper;
    }

    @Transactional(readOnly = true)
    public PagedModel<InventoryBalanceResponse> getAllBalances(
            Long categoryId,
            Long sizeId,
            String sku,
            Pageable pageable
    ) {
        Page<InventoryBalanceResponse> responsePage = searchDao.findAllWithFilters(
                        categoryId,
                        sizeId,
                        sku,
                        pageable
                )
                .map(inventoryMapper::toBalanceResponse);

        return new PagedModel<>(responsePage);
    }

    @Transactional(readOnly = true)
    public InventoryBalanceResponse getBalance(Long variantId) {

        InventoryBalance balance = balanceRepository
                .findByVariantId(variantId)
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );

        return inventoryMapper.toBalanceResponse(balance);
    }

    @Transactional
    public InventoryBalanceResponse receive(
            Long variantId,
            InventoryOperationRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(variantId);

        balance.setStockQuantity(
                balance.getStockQuantity() + request.quantity()
        );

        saveMovement(
                balance,
                InventoryMovementType.RECEIPT,
                request.quantity(),
                request.reason(),
                null
        );

        return inventoryMapper.toBalanceResponse(balance);
    }

    @Transactional
    public InventoryBalanceResponse writeOff(
            Long variantId,
            InventoryOperationRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(variantId);

        if (balance.getAvailableQuantity() < request.quantity()) {
            throw new InsufficientStockException(
                    "Not enough available stock for write-off"
            );
        }

        balance.setStockQuantity(
                balance.getStockQuantity() - request.quantity()
        );

        saveMovement(
                balance,
                InventoryMovementType.WRITE_OFF,
                request.quantity(),
                request.reason(),
                null
        );

        return inventoryMapper.toBalanceResponse(balance);
    }

    @Transactional
    public InventoryBalanceResponse adjust(
            Long variantId,
            InventoryAdjustmentRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(variantId);

        InventoryMovementType movementType;

        if (request.direction() == InventoryAdjustmentDirection.INCREASE) {

            balance.setStockQuantity(
                    balance.getStockQuantity() + request.quantity()
            );

            movementType = InventoryMovementType.ADJUSTMENT_IN;

        } else {

            if (balance.getAvailableQuantity() < request.quantity()) {
                throw new InsufficientStockException(
                        "Not enough available stock for adjustment"
                );
            }

            balance.setStockQuantity(
                    balance.getStockQuantity() - request.quantity()
            );

            movementType = InventoryMovementType.ADJUSTMENT_OUT;
        }

        saveMovement(
                balance,
                movementType,
                request.quantity(),
                request.reason(),
                null
        );

        return inventoryMapper.toBalanceResponse(balance);
    }

    @Transactional
    public InventoryBalanceResponse updateLowStockThreshold(
            Long variantId,
            UpdateLowStockThresholdRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(variantId);

        balance.setLowStockThreshold(request.threshold());

        return inventoryMapper.toBalanceResponse(balance);
    }

    private InventoryBalance getBalanceForUpdate(Long variantId) {

        return balanceRepository.findByVariantIdForUpdate(variantId)
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );
    }

    private void saveMovement(
            InventoryBalance balance,
            InventoryMovementType type,
            Integer quantity,
            String reason,
            Long orderId
    ) {
        InventoryMovement movement = new InventoryMovement();

        movement.setVariant(balance.getVariant());
        movement.setMovementType(type);
        movement.setQuantity(quantity);
        movement.setReason(reason);
        movement.setOrderId(orderId);
        movement.setCreatedAt(LocalDateTime.now());

        movementRepository.save(movement);
    }
}
