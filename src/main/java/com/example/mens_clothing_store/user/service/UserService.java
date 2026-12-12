package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.common.exception.EmailAlreadyExistsException;
import com.example.mens_clothing_store.common.security.JwtService;
import com.example.mens_clothing_store.user.dto.request.UserLoginRequest;
import com.example.mens_clothing_store.user.dto.request.UserRegistrationRequest;
import com.example.mens_clothing_store.user.dto.response.AuthResponse;
import com.example.mens_clothing_store.user.dto.response.UserResponse;
import com.example.mens_clothing_store.user.model.UserRole;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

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

        Users savedUser = userRepository.save(user);

        String token = jwtService.generateToken(savedUser.getEmail());

        UserResponse userResponse = new UserResponse(
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getRole(),
                savedUser.getPhoneNumber(),
                savedUser.getCreatedAt()
        );

        return new AuthResponse(userResponse, token);
    }

    public String login(UserLoginRequest request) {

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.email(),
                        request.password()
                )
        );

        return jwtService.generateToken(authentication.getName());
    }
}
