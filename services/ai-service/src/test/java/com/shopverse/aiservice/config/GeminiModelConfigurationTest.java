package com.shopverse.aiservice.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GeminiModelConfigurationTest {

    @Test
    @DisplayName("Should expose default Gemini model configuration parameters")
    void defaultConfiguration_matchesCostOptimizationStandards() {
        GeminiModelProperties properties = new GeminiModelProperties();

        // Chat model defaults to lower-cost Flash-Lite for routine testing
        assertThat(properties.getChatModel()).isEqualTo("gemini-3.5-flash-lite");

        // Optional complex reasoning model defaults to gemini-3.6-flash
        assertThat(properties.getComplexChatModel()).isEqualTo("gemini-3.6-flash");

        // Embedding model strictly preserved as gemini-embedding-001 at 768 dimensions
        assertThat(properties.getEmbeddingModel()).isEqualTo("gemini-embedding-001");
        assertThat(properties.getEmbeddingDimensions()).isEqualTo(768);
    }

    @Test
    @DisplayName("Should allow overriding chat and embedding parameters")
    void customConfiguration_canBeSet() {
        GeminiModelProperties properties = new GeminiModelProperties();
        properties.setChatModel("custom-gemini-model");
        properties.setComplexChatModel("custom-complex-model");
        properties.setEmbeddingModel("gemini-embedding-001");
        properties.setEmbeddingDimensions(768);

        assertThat(properties.getChatModel()).isEqualTo("custom-gemini-model");
        assertThat(properties.getComplexChatModel()).isEqualTo("custom-complex-model");
        assertThat(properties.getEmbeddingModel()).isEqualTo("gemini-embedding-001");
        assertThat(properties.getEmbeddingDimensions()).isEqualTo(768);
    }
}
