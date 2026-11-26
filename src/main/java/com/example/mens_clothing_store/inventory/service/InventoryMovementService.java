package com.example.mens_clothing_store.inventory.service;

import com.example.mens_clothing_store.inventory.dao.InventoryMovementSearchDao;
import com.example.mens_clothing_store.inventory.dto.response.InventoryMovementResponse;
import com.example.mens_clothing_store.inventory.mapper.InventoryMapper;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class InventoryMovementService {

    private final InventoryMovementSearchDao searchDao;
    private final InventoryMapper inventoryMapper;

    public InventoryMovementService(
            InventoryMovementSearchDao searchDao,
            InventoryMapper inventoryMapper
    ) {
        this.searchDao = searchDao;
        this.inventoryMapper = inventoryMapper;
    }

    @Transactional(readOnly = true)
    public List<InventoryMovementResponse> getMovements(
            Long variantId,
            InventoryMovementType type,
            LocalDateTime from,
            LocalDateTime to,
            String sku
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "Start date must be before end date"
            );
        }

        return searchDao.findAllWithFilters(
                        variantId,
                        type,
                        from,
                        to,
                        sku
                )
                .stream()
                .map(inventoryMapper::toMovementResponse)
                .toList();
    }
}