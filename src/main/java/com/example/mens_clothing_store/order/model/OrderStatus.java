package com.example.mens_clothing_store.order.model;

public enum OrderStatus {
    PENDING_PAYMENT,
    PROCESSING,
    SHIPPED,
    DELIVERED,
    CANCELLED,
    PAYMENT_FAILED,
    RETURN_REQUESTED,
    RETURNED
}