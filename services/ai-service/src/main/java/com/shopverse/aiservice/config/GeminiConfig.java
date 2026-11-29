package com.shopverse.aiservice.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI Google GenAI (Gemini) Client Configuration.
 * Builds the provider-agnostic ChatClient abstraction with default shopping assistant system instructions,
 * and configures the underlying com.google.genai.Client with real HTTP timeouts.
 */
@Configuration
public class GeminiConfig {

    public static final String DEFAULT_SYSTEM_PROMPT = """
            You are ShopVerse AI, an intelligent and polite shopping assistant for the ShopVerse platform.
            Your role is to assist customers with product recommendations, order inquiries, and platform policies.
            Always keep your answers concise, helpful, and focused on ShopVerse products and services.
            """;

    /**
     * Phase 7.1: Real Gemini Provider Timeout Configuration.
     * Injects the configured provider timeout into com.google.genai.Client HttpOptions.
     */
    @Bean
    @ConditionalOnMissingBean(Client.class)
    public Client googleGenAiClient(
            @Value("${spring.ai.google.genai.api-key:}") String apiKey,
            @Value("${ai.provider.timeout-seconds:30}") int timeoutSeconds) {

        HttpOptions httpOptions = HttpOptions.builder()
                .timeout(Math.max(1, timeoutSeconds) * 1000)
                .build();

        Client.Builder builder = Client.builder()
                .httpOptions(httpOptions);

        if (apiKey != null && !apiKey.isBlank()) {
            builder.apiKey(apiKey);
        }

        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean(ChatClient.class)
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(DEFAULT_SYSTEM_PROMPT)
                .build();
    }
}
