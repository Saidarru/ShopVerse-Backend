package com.shopverse.notificationservice;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class NotificationServiceApplicationTests {

    @Test
    @DisplayName("contextLoads: Spring Boot application context initializes successfully")
    void contextLoads() {
    }
}

