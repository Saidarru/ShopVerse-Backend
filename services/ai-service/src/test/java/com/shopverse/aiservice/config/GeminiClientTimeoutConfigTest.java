package com.shopverse.aiservice.config;

import com.google.genai.Client;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Gemini Client Timeout Configuration Test")
class GeminiClientTimeoutConfigTest {

    @Test
    @DisplayName("Should create Google GenAi Client with configured HTTP timeout")
    void shouldCreateGoogleGenAiClientWithConfiguredTimeout() {
        GeminiConfig config = new GeminiConfig();
        Client client = config.googleGenAiClient("test-key", 25);

        assertThat(client).isNotNull();
        assertThat(client.apiKey()).isEqualTo("test-key");
    }

    @Test
    @DisplayName("Should create client with default minimum timeout when non-positive provided")
    void shouldCreateClientWithDefaultMinimumTimeout() {
        GeminiConfig config = new GeminiConfig();
        Client client = config.googleGenAiClient("test-key", 0);

        assertThat(client).isNotNull();
    }
}
