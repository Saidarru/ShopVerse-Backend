package com.shopverse.aiservice;

import com.shopverse.aiservice.config.TestAiConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Context load verification for ShopVerse AI Service foundation.
 * Runs completely offline without calling external AI providers or databases.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class AiServiceApplicationTests {

    @Test
    @DisplayName("AI Service Spring context loads cleanly offline")
    void contextLoads() {
        // Verifies the application context initializes without missing beans or configuration failures
    }
}
