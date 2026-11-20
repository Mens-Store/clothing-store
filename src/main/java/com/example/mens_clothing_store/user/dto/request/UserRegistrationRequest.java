package com.example.mens_clothing_store.user.dto.request;

import jakarta.validation.constraints.*;

public record UserRegistrationRequest(

        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        @NotBlank
        @Size(min = 8, max = 72)
        String password,

        @NotBlank
        @Size(max = 100)
        String firstName,

        @NotBlank
        @Size(max = 100)
        String lastName,

        @NotBlank
        @Pattern(regexp = "^\\+?[0-9]{10,15}$")
        String phone

) {}