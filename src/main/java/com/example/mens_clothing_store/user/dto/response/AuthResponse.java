package com.example.mens_clothing_store.user.dto.response;

public record AuthResponse(
        UserResponse user,
        String accessToken,
        String refreshToken
) {
}
