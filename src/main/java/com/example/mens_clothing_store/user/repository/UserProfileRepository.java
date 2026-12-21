package com.example.mens_clothing_store.user.repository;

import com.example.mens_clothing_store.user.model.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
}
