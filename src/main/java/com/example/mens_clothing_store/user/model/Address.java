package com.example.mens_clothing_store.user.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_addresses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Address {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Column(nullable = false, length = 50)
    private String title;

    @Column(nullable = false, length = 100)
    private String country;

    @Column(length = 100)
    private String region;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(length = 150)
    private String street;

    @Column(length = 30)
    private String house;

    @Column(length = 30)
    private String apartment;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "default_address", nullable = false)
    private boolean defaultAddress;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Address(
            Users user,
            String title,
            String country,
            String region,
            String city,
            String street,
            String house,
            String apartment,
            String postalCode
    ) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        this.user = user;
        changeTitle(title);
        changeCountry(country);
        changeRegion(region);
        changeCity(city);
        changeStreet(street);
        changeHouse(house);
        changeApartment(apartment);
        changePostalCode(postalCode);
    }

    public void changeTitle(String title) {
        this.title = requireText(title, "Title", 50);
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

    public void changeStreet(String street) {
        this.street = normalizeOptional(street, 150);
    }

    public void changeHouse(String house) {
        this.house = normalizeOptional(house, 30);
    }

    public void changeApartment(String apartment) {
        this.apartment = normalizeOptional(apartment, 30);
    }

    public void changePostalCode(String postalCode) {
        this.postalCode = normalizeOptional(postalCode, 20);
    }

    public void setAsDefault() {
        this.defaultAddress = true;
    }

    public void removeDefault() {
        this.defaultAddress = false;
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
        this.createdAt = LocalDateTime.now();
    }
}