package com.example.mens_clothing_store.catalog.dto.response;

import jakarta.validation.constraints.NotEmpty;

public record ColorCreateResponse(

        String name,
        String code,
        String hexCode
) {
}
