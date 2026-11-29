package com.shopverse.aiservice.dto;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.model.Conversation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Detailed DTO representation of an AI conversation including all historical message turns.
 * Used for restoring conversation context across browser reloads and sessions.
 */
public record ConversationDetailDto(
        UUID id,
        String title,
        String agentType,
        Instant createdAt,
        Instant updatedAt,
        List<ConversationMessageDto> messages
) {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public static ConversationDetailDto fromEntity(Conversation conversation) {
        List<ConversationMessageDto> msgDtos = conversation.getMessages() != null
                ? conversation.getMessages().stream()
                        .map(m -> {
                            List<ProductCardDto> products = List.of();
                            if (m.getMetadata() != null && !m.getMetadata().isBlank()) {
                                try {
                                    products = OBJECT_MAPPER.readValue(
                                            m.getMetadata(),
                                            new TypeReference<List<ProductCardDto>>() {}
                                    );
                                } catch (Exception ignored) {
                                    // Fallback if metadata is not serialized product cards
                                }
                            }
                            return ConversationMessageDto.of(m.getRole(), m.getContent(), m.getCreatedAt(), products);
                        })
                        .toList()
                : List.of();

        return new ConversationDetailDto(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getAgentType() != null ? conversation.getAgentType().name() : "CUSTOMER",
                conversation.getCreatedAt(),
                conversation.getUpdatedAt(),
                msgDtos
        );
    }
}
