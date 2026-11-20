package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.Color;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ColorRepository extends JpaRepository<Color, Long> {
}
