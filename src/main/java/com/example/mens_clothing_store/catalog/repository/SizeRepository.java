package com.example.mens_clothing_store.catalog.repository;

import com.example.mens_clothing_store.catalog.model.Size;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SizeRepository extends JpaRepository<Size, Long> {

    List<Size> findAllByOrderBySortOrderAsc();

}
