package com.shopverse.aiservice.dto;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

/**
 * Immutable DTO representing a historical message turn within an AI conversation.
 * Safe for in-process Caffeine caching and context window assembly.
 *
 * @param role Message role, e.g. "user", "assistant", "system"
 * @param content Textual content of the message
 * @param createdAt Creation timestamp
 * @param products Optional structured product card recommendations attached to this turn
 */
public record ConversationMessageDto(
        String role,
        String content,
        Instant createdAt,
        List<ProductCardDto> products
) implements Serializable {

    public ConversationMessageDto(String role, String content, Instant createdAt) {
        this(role, content, createdAt, List.of());
    }

    public static ConversationMessageDto of(String role, String content, Instant createdAt) {
        return new ConversationMessageDto(role, content, createdAt != null ? createdAt : Instant.now(), List.of());
    }

    public static ConversationMessageDto of(String role, String content, Instant createdAt, List<ProductCardDto> products) {
        return new ConversationMessageDto(role, content, createdAt != null ? createdAt : Instant.now(), products != null ? products : List.of());
    }
}
