package com.example.mens_clothing_store.delivery.model;

public enum DeliveryStatus {
    CREATED,
    WAITING_FOR_HANDOVER,
    IN_TRANSIT,
    READY_FOR_PICKUP,
    DELIVERED,
    RETURNED,
    CANCELLED
}