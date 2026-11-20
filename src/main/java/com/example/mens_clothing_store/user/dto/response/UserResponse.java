package com.example.mens_clothing_store.user.dto.response;

import java.time.LocalDateTime;

public record UserResponse(

        Long id,
        String email,
        String firstName,
        String lastName,
        String phone,
        LocalDateTime createdAt

) {}
