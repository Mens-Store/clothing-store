package com.example.mens_clothing_store.inventory.mapper;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.inventory.dto.response.InventoryBalanceResponse;
import com.example.mens_clothing_store.inventory.dto.response.InventoryMovementResponse;
import com.example.mens_clothing_store.inventory.dto.response.InventoryReservationResponse;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import org.springframework.stereotype.Component;

@Component
public class InventoryMapper {

    public InventoryBalanceResponse toBalanceResponse(
            InventoryBalance balance
    ) {
        ProductVariant variant = balance.getVariant();

        return new InventoryBalanceResponse(
                balance.getId(),
                variant.getId(),
                variant.getProductColor().getProduct().getName(),
                variant.getProductColor().getProduct().getCategory().getName(),
                variant.getSku(),
                variant.getProductColor().getColor().getName(),
                variant.getSize().getName(),
                balance.getStockQuantity(),
                balance.getReservedQuantity(),
                balance.getAvailableQuantity(),
                balance.getLowStockThreshold(),
                balance.getCostPrice(),
                balance.getAvailableQuantity() <= balance.getLowStockThreshold()
        );
    }

    public InventoryMovementResponse toMovementResponse(
            InventoryMovement movement
    ) {
        ProductVariant variant = movement.getVariant();

        return new InventoryMovementResponse(
                movement.getId(),
                variant.getId(),
                variant.getProductColor().getProduct().getName(),
                variant.getSku(),
                movement.getMovementType(),
                movement.getQuantity(),
                movement.getReason(),
                movement.getOrderId(),
                movement.getCreatedAt()
        );
    }

    public InventoryReservationResponse toReservationResponse(
            InventoryReservation reservation
    ) {
        ProductVariant variant = reservation.getVariant();

        return new InventoryReservationResponse(
                reservation.getId(),
                variant.getId(),
                variant.getProductColor().getProduct().getName(),
                variant.getSku(),
                reservation.getOrderId(),
                reservation.getQuantity(),
                reservation.getStatus(),
                reservation.getExpiresAt(),
                reservation.getCreatedAt()
        );
    }
}