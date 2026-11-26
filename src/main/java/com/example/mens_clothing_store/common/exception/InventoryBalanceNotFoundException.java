package com.example.mens_clothing_store.common.exception;

public class InventoryBalanceNotFoundException extends RuntimeException {
    public InventoryBalanceNotFoundException(String message) {
        super(message);
    }
}
