package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.delivery.model.DeliveryProvider;
import com.example.mens_clothing_store.delivery.model.DeliveryStatus;

import java.math.BigDecimal;

public record DeliveryResponse(

        Long id,
        DeliveryProvider provider,
        DeliveryMethod method,
        DeliveryStatus status,
        String recipientName,
        String recipientPhone,
        String country,
        String region,
        String city,
        String postalCode,
        String street,
        String house,
        String apartment,
        String pickupPointCode,
        String pickupPointName,
        String pickupPointAddress,
        BigDecimal deliveryCost,
        String externalShipmentId,
        String trackingNumber

) {}
