package com.example.mens_clothing_store.user.dto.response;

import com.example.mens_clothing_store.user.model.UserRole;

import java.time.LocalDateTime;

public record UserResponse(

        Long id,
        String email,
        UserRole role,
        String phone,
        LocalDateTime createdAt

) {}
