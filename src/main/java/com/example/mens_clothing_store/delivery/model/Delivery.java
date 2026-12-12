package com.example.mens_clothing_store.delivery.model;

import com.example.mens_clothing_store.order.model.Order;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "deliveries",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_deliveries_order",
                        columnNames = "order_id"
                )
        },
        indexes = {
                @Index(
                        name = "idx_deliveries_tracking_number",
                        columnList = "tracking_number"
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryMethod method;

    @Column(name = "recipient_name", nullable = false, length = 150)
    private String recipientName;

    @Column(name = "recipient_phone", nullable = false, length = 20)
    private String recipientPhone;

    @Column(nullable = false, length = 100)
    private String country;

    @Column(length = 100)
    private String region;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(length = 150)
    private String street;

    @Column(length = 30)
    private String house;

    @Column(length = 30)
    private String apartment;

    @Column(name = "pickup_point_code", length = 100)
    private String pickupPointCode;

    @Column(name = "pickup_point_name", length = 150)
    private String pickupPointName;

    @Column(name = "pickup_point_address", length = 300)
    private String pickupPointAddress;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "external_shipment_id", length = 150)
    private String externalShipmentId;

    @Column(name = "tracking_number", length = 150)
    private String trackingNumber;

    @Column(name = "delivery_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryCost;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status = DeliveryStatus.CREATED;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public Delivery(
            Order order,
            DeliveryProvider provider,
            DeliveryMethod method,
            String recipientName,
            String recipientPhone,
            String country,
            String region,
            String city,
            String postalCode,
            BigDecimal deliveryCost
    ) {
        if (order == null || provider == null || method == null) {
            throw new IllegalArgumentException(
                    "Order, provider and method are required"
            );
        }

        this.order = order;
        this.provider = provider;
        this.method = method;

        changeRecipientName(recipientName);
        changeRecipientPhone(recipientPhone);
        changeCountry(country);
        changeRegion(region);
        changeCity(city);
        changePostalCode(postalCode);
        changeDeliveryCost(deliveryCost);
    }

    public void changeRecipientName(String recipientName) {
        this.recipientName = requireText(recipientName, "Recipient name", 150);
    }

    public void changeRecipientPhone(String recipientPhone) {
        this.recipientPhone = requireText(recipientPhone, "Recipient phone", 20);
    }

    public void changeCountry(String country) {
        this.country = requireText(country, "Country", 100);
    }

    public void changeRegion(String region) {
        this.region = normalizeOptional(region, 100);
    }

    public void changeCity(String city) {
        this.city = requireText(city, "City", 100);
    }

    public void changePostalCode(String postalCode) {
        this.postalCode = normalizeOptional(postalCode, 20);
    }

    public void setCourierAddress(
            String street,
            String house,
            String apartment
    ) {
        if (method != DeliveryMethod.COURIER) {
            throw new IllegalStateException("Delivery method is not courier");
        }

        this.street = requireText(street, "Street", 150);
        this.house = requireText(house, "House", 30);
        this.apartment = normalizeOptional(apartment, 30);

        clearPickupPoint();
    }

    public void selectPickupPoint(
            String code,
            String name,
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        if (method != DeliveryMethod.PICKUP_POINT) {
            throw new IllegalStateException("Delivery method is not pickup point");
        }

        this.pickupPointCode = requireText(code, "Pickup point code", 100);
        this.pickupPointName = requireText(name, "Pickup point name", 150);
        this.pickupPointAddress = requireText(address, "Pickup point address", 300);

        validateCoordinates(latitude, longitude);

        this.latitude = latitude;
        this.longitude = longitude;

        clearCourierAddress();
    }

    public void changeDeliveryCost(BigDecimal deliveryCost) {
        if (deliveryCost == null
                || deliveryCost.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Delivery cost cannot be negative"
            );
        }

        this.deliveryCost = deliveryCost;
    }

    public void assignExternalShipmentId(String externalShipmentId) {
        if (externalShipmentId == null || externalShipmentId.isBlank()) {
            throw new IllegalArgumentException(
                    "External shipment ID cannot be blank"
            );
        }

        if (this.externalShipmentId != null) {
            throw new IllegalStateException(
                    "External shipment ID is already assigned"
            );
        }

        this.externalShipmentId = externalShipmentId.trim();
    }

    public void assignTrackingNumber(String trackingNumber) {
        this.trackingNumber = requireText(
                trackingNumber,
                "Tracking number",
                150
        );
    }

    public void markAsWaitingForHandover() {
        if (status != DeliveryStatus.CREATED) {
            throw new IllegalStateException("Invalid delivery transition");
        }

        status = DeliveryStatus.WAITING_FOR_HANDOVER;
    }

    public void markAsInTransit() {
        if (status != DeliveryStatus.WAITING_FOR_HANDOVER) {
            throw new IllegalStateException("Invalid delivery transition");
        }

        status = DeliveryStatus.IN_TRANSIT;
    }

    public void markAsReadyForPickup() {
        if (status != DeliveryStatus.IN_TRANSIT) {
            throw new IllegalStateException("Invalid delivery transition");
        }

        status = DeliveryStatus.READY_FOR_PICKUP;
    }

    public void markAsDelivered() {
        if (status != DeliveryStatus.IN_TRANSIT
                && status != DeliveryStatus.READY_FOR_PICKUP) {
            throw new IllegalStateException("Invalid delivery transition");
        }

        status = DeliveryStatus.DELIVERED;
    }

    public void markAsReturned() {
        if (status == DeliveryStatus.DELIVERED
                || status == DeliveryStatus.CANCELLED
                || status == DeliveryStatus.RETURNED) {
            throw new IllegalStateException("Invalid delivery transition");
        }

        status = DeliveryStatus.RETURNED;
    }

    public void cancel() {
        if (status == DeliveryStatus.DELIVERED
                || status == DeliveryStatus.RETURNED) {
            throw new IllegalStateException("Delivery cannot be cancelled");
        }

        status = DeliveryStatus.CANCELLED;
    }

    private void clearPickupPoint() {
        this.pickupPointCode = null;
        this.pickupPointName = null;
        this.pickupPointAddress = null;
        this.latitude = null;
        this.longitude = null;
    }

    private void clearCourierAddress() {
        this.street = null;
        this.house = null;
        this.apartment = null;
    }

    private void validateCoordinates(
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException("Coordinates are required");
        }

        if (latitude.compareTo(BigDecimal.valueOf(-90)) < 0
                || latitude.compareTo(BigDecimal.valueOf(90)) > 0) {
            throw new IllegalArgumentException("Invalid latitude");
        }

        if (longitude.compareTo(BigDecimal.valueOf(-180)) < 0
                || longitude.compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new IllegalArgumentException("Invalid longitude");
        }
    }

    private String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " cannot be blank");
        }

        String normalized = value.trim();

        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " is too long");
        }

        return normalized;
    }

    private String normalizeOptional(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String normalized = value.trim();

        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException("Value is too long");
        }

        return normalized;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
