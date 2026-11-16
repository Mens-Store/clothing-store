package com.example.mens_clothing_store.user.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record AddressCreateRequest(

        @NotBlank
        @Size(max = 100)
        String country,

        @NotBlank
        @Size(max = 100)
        String city,

        @NotBlank
        @Size(max = 150)
        String street,

        @NotBlank
        @Size(max = 30)
        String houseNumber,

        @Size(max = 30)
        String apartment,

        @Size(max = 20)
        String postalCode,

        boolean defaultAddress

) {}
