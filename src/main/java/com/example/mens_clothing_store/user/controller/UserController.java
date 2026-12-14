package com.example.mens_clothing_store.user.controller;

import com.example.mens_clothing_store.user.dto.request.RefreshTokenRequest;
import com.example.mens_clothing_store.user.dto.request.UserLoginRequest;
import com.example.mens_clothing_store.user.dto.request.UserRegistrationRequest;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.dto.response.TokenResponse;
import com.example.mens_clothing_store.user.service.UserService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@AllArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> userResponse(
            @Valid @RequestBody UserRegistrationRequest userRequest
    ) {
        AuthResponse response = userService.register(userRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody UserLoginRequest userRequest
    ) {
        return ResponseEntity.ok(userService.login(userRequest));
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        return ResponseEntity.ok(userService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        userService.logout(request);
        return ResponseEntity.noContent().build();
    }
}
