package com.example.mens_clothing_store.catalog.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "colors")
@Getter
@Setter
@NoArgsConstructor
public class Color {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(name = "hex_code", length = 7)
    private String hexCode;

    public Color(String name, String code, String hexCode) {
        this.name = name;
        this.code = code;
        this.hexCode = hexCode;
    }
}