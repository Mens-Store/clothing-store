package com.example.mens_clothing_store.catalog.dto.request;

import jakarta.validation.constraints.NotEmpty;

public record ColorCreateRequest(
        @NotEmpty
        String name,

        @NotEmpty
        String code,

        @NotEmpty
        String hexCode

) {
}
