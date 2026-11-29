package com.shopverse.userservice;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class UserServiceApplicationTests {

    @Test
    @DisplayName("Application Context loads successfully with test profile and Flyway migrations")
    void contextLoads() {
        // Verifies the Spring context, security beans, and database connectivity initialize cleanly
    }
}

