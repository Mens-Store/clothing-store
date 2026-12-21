package com.example.mens_clothing_store.order.dto;

import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.delivery.model.DeliveryProvider;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Snapshot of delivery details captured at checkout time.
 * The order never references a mutable user address.
 */
public record DeliveryDetailsRequest(

        @NotBlank
        @Size(max = 150)
        String recipientName,

        @NotBlank
        @Pattern(regexp = "^\\+?[0-9]{10,15}$")
        String recipientPhone,

        @NotNull
        DeliveryProvider provider,

        @NotNull
        DeliveryMethod method,

        @NotBlank
        @Size(max = 100)
        String country,

        @Size(max = 100)
        String region,

        @NotBlank
        @Size(max = 100)
        String city,

        @Size(max = 20)
        String postalCode,

        @Size(max = 150)
        String street,

        @Size(max = 30)
        String house,

        @Size(max = 30)
        String apartment,

        @Size(max = 100)
        String pickupPointCode,

        @Size(max = 150)
        String pickupPointName,

        @Size(max = 300)
        String pickupPointAddress,

        @DecimalMin("-90.0")
        @DecimalMax("90.0")
        BigDecimal latitude,

        @DecimalMin("-180.0")
        @DecimalMax("180.0")
        BigDecimal longitude

) {}
