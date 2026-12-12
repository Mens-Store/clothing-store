package com.example.mens_clothing_store.user.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(
        name = "users",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_users_email",
                        columnNames = "email"
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Users {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UserRole role = UserRole.CUSTOMER;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Users(String email, String passwordHash) {
        changeEmail(email);
        changePasswordHash(passwordHash);
    }

    public static Users register(String email, String phoneNumber, String encodedPassword) {
        Users user = new Users();

        user.email = email;
        user.phoneNumber = phoneNumber;
        user.password = encodedPassword;
        user.role = UserRole.CUSTOMER;
        user.enabled = true;

        return user;
    }

    public void changeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email cannot be blank");
        }

        this.email = email.trim().toLowerCase(Locale.ROOT);
    }

    public void changePasswordHash(String password) {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password hash cannot be blank");
        }

        this.password = password;
    }

    public void changePhoneNumber(String phoneNumber) {
        if (phoneNumber != null && phoneNumber.isBlank()) {
            throw new IllegalArgumentException("Phone number cannot be blank");
        }

        this.phoneNumber = phoneNumber == null ? null : phoneNumber.trim();
    }

    public void changeRole(UserRole role) {
        if (role == null) {
            throw new IllegalArgumentException("Role cannot be null");
        }

        this.role = role;
    }

    public void enable() {
        this.enabled = true;
    }

    public void disable() {
        this.enabled = false;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}