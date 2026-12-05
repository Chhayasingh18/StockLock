package com.stocklock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class StockLockApplicationTests {

    @Test
    @DisplayName("Context Loads - Verifies that the Spring Boot application context starts successfully")
    void contextLoads() {
        // Application context loaded successfully
    }
}
