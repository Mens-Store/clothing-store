package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.cart.service.CartService;
import com.example.mens_clothing_store.common.exception.EmailAlreadyExistsException;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.user.dto.request.RefreshTokenRequest;
import com.example.mens_clothing_store.user.dto.request.UserLoginRequest;
import com.example.mens_clothing_store.user.dto.request.UserRegistrationRequest;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.dto.response.TokenResponse;
import com.example.mens_clothing_store.user.dto.response.UserResponse;
import com.example.mens_clothing_store.user.model.UserProfile;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserProfileRepository;
import com.example.mens_clothing_store.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final CartService cartService;

    @Transactional
    public AuthResponse register(UserRegistrationRequest request) {

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String phone = request.phone().trim();

        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException("Email already exists");
        }

        Users user = Users.register(
                email,
                phone,
                passwordEncoder.encode(request.password())
        );

        Users savedUser = saveNewUser(user);

        UserProfile profile = new UserProfile(savedUser);
        profile.changeFirstName(request.firstName());
        profile.changeLastName(request.lastName());
        userProfileRepository.save(profile);

        cartService.createForUser(savedUser);

        return buildAuthResponse(savedUser);
    }

    private Users saveNewUser(Users user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (isEmailUniqueViolation(ex)) {
                throw new EmailAlreadyExistsException("Email already exists");
            }
            throw ex;
        }
    }

    private static boolean isEmailUniqueViolation(Throwable throwable) {
        Throwable current = throwable;

        while (current != null) {
            String message = current.getMessage();

            if (message != null) {
                String normalized = message.toLowerCase(Locale.ROOT);

                if (normalized.contains("uk_users_email")
                        || ((normalized.contains("duplicate")
                        || normalized.contains("unique"))
                        && normalized.contains("email"))) {
                    return true;
                }
            }

            current = current.getCause();
        }

        return false;
    }

    @Transactional
    public AuthResponse login(UserLoginRequest request) {

        String email = request.email().trim().toLowerCase(Locale.ROOT);

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        email,
                        request.password()
                )
        );

        Users user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        return buildAuthResponse(user);
    }

    public TokenResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.RotationResult rotation = refreshTokenService.rotate(request.refreshToken());

        return new TokenResponse(
                jwtService.generateToken(rotation.user().getEmail()),
                rotation.refreshToken()
        );
    }

    public void logout(RefreshTokenRequest request) {
        refreshTokenService.revoke(request.refreshToken());
    }

    private AuthResponse buildAuthResponse(Users user) {
        String accessToken = jwtService.generateToken(user.getEmail());
        String refreshToken = refreshTokenService.issue(user);

        return new AuthResponse(toUserResponse(user), accessToken, refreshToken);
    }

    private static UserResponse toUserResponse(Users user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getRole(),
                user.getPhoneNumber(),
                user.getCreatedAt()
        );
    }
}
