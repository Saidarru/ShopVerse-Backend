package com.shopverse.aiservice.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Strongly-typed externalized configuration properties for AI Chat LLM providers.
 * Allows decoupling business and agent logic from specific AI providers.
 * Supported providers: "gemini", "openai", "anthropic", "mock".
 */
@Configuration
@ConfigurationProperties(prefix = "ai.chat")
public class AiChatProperties {

    private static final Logger log = LoggerFactory.getLogger(AiChatProperties.class);

    private static final List<String> SUPPORTED_PROVIDERS = List.of("gemini", "openai", "anthropic", "mock");

    /**
     * Active AI chat provider. Defaults to "gemini".
     */
    private String provider = "gemini";

    /**
     * Active chat model identifier (e.g. "gemini-3.5-flash-lite", "gpt-4o", "claude-3-5-sonnet").
     */
    private String model = "gemini-3.5-flash-lite";

    /**
     * Provider API key.
     */
    private String apiKey = "";

    /**
     * Sampling temperature for chat completions. Defaults to 0.7.
     */
    private double temperature = 0.7;

    /**
     * Maximum output tokens for response generation. Defaults to 2048.
     */
    private int maxTokens = 2048;

    /**
     * Whether to strictly enforce presence of credentials at startup.
     */
    private boolean requireCredentials = true;

    @PostConstruct
    public void validate() {
        if (provider == null || provider.isBlank()) {
            this.provider = "gemini";
        } else {
            this.provider = provider.trim().toLowerCase();
        }

        if (!SUPPORTED_PROVIDERS.contains(this.provider)) {
            throw new IllegalStateException(
                    "Unsupported AI chat provider: '" + provider + "'. Supported providers are: "
                            + String.join(", ", SUPPORTED_PROVIDERS) + ".");
        }

        if (model == null || model.isBlank()) {
            this.model = "gemini-3.5-flash-lite";
        } else {
            this.model = model.trim();
        }

        if (requireCredentials && !this.provider.equals("mock")) {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                throw new IllegalStateException(
                        "Missing API key for active AI chat provider '" + provider
                                + "'. Configure 'ai.chat.api-key' or provider environment variable.");
            }
        }

        log.info("Initialized AiChatProperties: provider=[{}], model=[{}], temperature=[{}], maxTokens=[{}]",
                this.provider, this.model, this.temperature, this.maxTokens);
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public boolean isRequireCredentials() {
        return requireCredentials;
    }

    public void setRequireCredentials(boolean requireCredentials) {
        this.requireCredentials = requireCredentials;
    }
}
