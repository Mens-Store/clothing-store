package com.example.mens_clothing_store.inventory.service;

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
        Page<InventoryBalanceResponse> responsePage =
                searchDao.findAllWithFilters(
                        categoryId,
                        sizeId,
                        sku,
                        pageable
                ).map(inventoryMapper::toBalanceResponse);

        return new PagedModel<>(responsePage);
    }

    @Transactional(readOnly = true)
    public InventoryBalanceResponse getBalance(Long variantId) {
        InventoryBalance balance = getBalanceOrThrow(variantId);

        return inventoryMapper.toBalanceResponse(balance);
    }

    @Transactional
    public InventoryBalanceResponse receive(
            Long variantId,
            InventoryOperationRequest request
    ) {
        InventoryBalance balance = getBalanceForUpdate(variantId);

        balance.receive(request.quantity());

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

        balance.writeOff(request.quantity());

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
            balance.adjustIncrease(request.quantity());
            movementType = InventoryMovementType.ADJUSTMENT_IN;
        } else {
            balance.adjustDecrease(request.quantity());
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

        balance.updateLowStockThreshold(request.threshold());

        return inventoryMapper.toBalanceResponse(balance);
    }

    private InventoryBalance getBalanceOrThrow(Long variantId) {
        return balanceRepository.findByVariantId(variantId)
                .orElseThrow(() ->
                        new InventoryBalanceNotFoundException(
                                "Inventory balance not found"
                        )
                );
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
        InventoryMovement movement = new InventoryMovement(
                balance.getVariant(),
                type,
                quantity,
                reason,
                orderId,
                balance.getVariant().getPrice(),
                balance.getCostPrice(),
                LocalDateTime.now()
        );

        movementRepository.save(movement);
    }
}
