package com.example.mens_clothing_store.user.service;

import com.example.mens_clothing_store.common.exception.UserNotFoundException;
import com.example.mens_clothing_store.user.model.UserPrincipal;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;

import lombok.AllArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@AllArgsConstructor
public class MyUserDetailsService implements UserDetailsService {

    private final UserRepository repository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {

        Users user = repository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        return new UserPrincipal(user);
    }
}
