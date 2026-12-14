package com.example.mens_clothing_store.user.dto.response;

public record TokenResponse(
        String accessToken,
        String refreshToken
) {
}
