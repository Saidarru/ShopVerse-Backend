package com.shopverse.aiservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Strongly typed configuration properties for Google Gemini models in ShopVerse AI.
 * Provides configurable chat model (gemini-3.5-flash-lite) for cost and quota optimization,
 * while preserving the gemini-embedding-001 vector representation.
 */
@Configuration
@ConfigurationProperties(prefix = "shopverse.gemini")
public class GeminiModelProperties {

    /**
     * Default chat model for routine testing and conversational interactions.
     * Defaults to cost-optimized 'gemini-3.5-flash-lite'.
     */
    private String chatModel = "gemini-3.5-flash-lite";

    /**
     * Optional complex reasoning model for heavy multi-step analysis.
     * Defaults to 'gemini-3.6-flash'.
     */
    private String complexChatModel = "gemini-3.6-flash";

    /**
     * Embedding model used for Qdrant vector representation.
     * Strictly preserved as 'gemini-embedding-001'.
     */
    private String embeddingModel = "gemini-embedding-001";

    /**
     * Embedding vector dimension count.
     * Strictly preserved as 768.
     */
    private int embeddingDimensions = 768;

    public String getChatModel() {
        return chatModel;
    }

    public void setChatModel(String chatModel) {
        this.chatModel = chatModel;
    }

    public String getComplexChatModel() {
        return complexChatModel;
    }

    public void setComplexChatModel(String complexChatModel) {
        this.complexChatModel = complexChatModel;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    public int getEmbeddingDimensions() {
        return embeddingDimensions;
    }

    public void setEmbeddingDimensions(int embeddingDimensions) {
        this.embeddingDimensions = embeddingDimensions;
    }
}
