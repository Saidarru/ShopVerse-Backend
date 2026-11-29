package com.shopverse.aiservice.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Strongly-typed externalized configuration properties for AI Embedding models.
 * Completely decoupled from chat provider configuration, allowing independent
 * provider combinations (e.g. Gemini Chat + Gemini Embeddings, or OpenAI Chat + Gemini Embeddings).
 */
@Configuration
@ConfigurationProperties(prefix = "ai.embedding")
public class AiEmbeddingProperties {

    private static final Logger log = LoggerFactory.getLogger(AiEmbeddingProperties.class);

    private static final List<String> SUPPORTED_PROVIDERS = List.of("gemini", "openai", "anthropic", "mock");

    /**
     * Active AI embedding provider. Defaults to "gemini".
     */
    private String provider = "gemini";

    /**
     * Active embedding model identifier (e.g. "gemini-embedding-001", "text-embedding-3-small").
     */
    private String model = "gemini-embedding-001";

    /**
     * Embedding vector dimension count. Strictly 768 for Qdrant shopverse-knowledge collection.
     */
    private int dimensions = 768;

    /**
     * Provider API key for embeddings.
     */
    private String apiKey = "";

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
                    "Unsupported AI embedding provider: '" + provider + "'. Supported providers are: "
                            + String.join(", ", SUPPORTED_PROVIDERS) + ".");
        }

        if (model == null || model.isBlank()) {
            this.model = "gemini-embedding-001";
        } else {
            this.model = model.trim();
        }

        if (requireCredentials && !this.provider.equals("mock")) {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                throw new IllegalStateException(
                        "Missing API key for active AI embedding provider '" + provider
                                + "'. Configure 'ai.embedding.api-key' or provider environment variable.");
            }
        }

        log.info("Initialized AiEmbeddingProperties: provider=[{}], model=[{}], dimensions=[{}]",
                this.provider, this.model, this.dimensions);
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

    public int getDimensions() {
        return dimensions;
    }

    public void setDimensions(int dimensions) {
        this.dimensions = dimensions;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public boolean isRequireCredentials() {
        return requireCredentials;
    }

    public void setRequireCredentials(boolean requireCredentials) {
        this.requireCredentials = requireCredentials;
    }
}
