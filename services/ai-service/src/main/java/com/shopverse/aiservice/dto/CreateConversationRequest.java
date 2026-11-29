package com.shopverse.aiservice.dto;

import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a new customer AI conversation session.
 * The title is optional; defaults to "New Chat" when omitted or blank.
 */
public record CreateConversationRequest(
        @Size(max = 255, message = "Title must not exceed 255 characters")
        String title
) {}
