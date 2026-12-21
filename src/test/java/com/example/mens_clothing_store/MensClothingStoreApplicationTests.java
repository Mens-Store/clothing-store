package com.example.mens_clothing_store;

import com.example.mens_clothing_store.config.TestContainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class MensClothingStoreApplicationTests {

	@Test
	void contextLoads() {
	}

}
