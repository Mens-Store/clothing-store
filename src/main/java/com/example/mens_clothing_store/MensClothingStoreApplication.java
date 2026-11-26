package com.example.mens_clothing_store;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MensClothingStoreApplication {

	public static void main(String[] args) {
		SpringApplication.run(MensClothingStoreApplication.class, args);
	}

}
