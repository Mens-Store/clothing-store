package com.example.mens_clothing_store.catalog.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductCreateRequest(

        @NotBlank(message = "Название обязательно")
        @Size(max = 150)
        String name,

        @Size(max = 5000)
        String description,

        @NotNull(message = "Необходимо выбрать категорию")
        @Positive
        Long categoryId,

        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        BigDecimal basePrice

) {}
