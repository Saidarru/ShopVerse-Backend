package com.shopverse.aiservice.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Structured AI assistant chat response with RAG source attribution.
 *
 * @param conversationId UUID of the persistent conversation session.
 * @param response Assistant response text.
 * @param role Message role, typically "assistant".
 * @param createdAt Timestamp when response was generated.
 * @param cached Whether this response was served from the in-process Caffeine cache.
 * @param sources List of document/knowledge sources cited in the response.
 */
public record ChatResponse(
        UUID conversationId,
        String response,
        String role,
        Instant createdAt,
        boolean cached,
        List<String> sources,
        List<ProductCardDto> products
) {
    // Backward-compatible 6-argument constructor
    public ChatResponse(UUID conversationId, String response, String role, Instant createdAt, boolean cached, List<String> sources) {
        this(conversationId, response, role, createdAt, cached, sources != null ? sources : List.of(), List.of());
    }

    // Backward-compatible 5-argument constructor
    public ChatResponse(UUID conversationId, String response, String role, Instant createdAt, boolean cached) {
        this(conversationId, response, role, createdAt, cached, List.of(), List.of());
    }

    public static ChatResponse of(UUID conversationId, String response, boolean cached) {
        return new ChatResponse(conversationId, response, "assistant", Instant.now(), cached, List.of(), List.of());
    }

    public static ChatResponse of(UUID conversationId, String response, boolean cached, List<String> sources) {
        return new ChatResponse(conversationId, response, "assistant", Instant.now(), cached, sources != null ? sources : List.of(), List.of());
    }

    public static ChatResponse of(UUID conversationId, String response, boolean cached, List<String> sources, List<ProductCardDto> products) {
        return new ChatResponse(conversationId, response, "assistant", Instant.now(), cached, sources != null ? sources : List.of(), products != null ? products : List.of());
    }
}
