package com.example.mens_clothing_store.catalog.dto.response;

import jakarta.validation.constraints.NotEmpty;

public record CategoryCreateResponse(

        String name,
        String slug,
        Long parentId
) {
}
