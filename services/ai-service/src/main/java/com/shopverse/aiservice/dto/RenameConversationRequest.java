package com.shopverse.aiservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for renaming an existing customer AI conversation session.
 */
public record RenameConversationRequest(
        @NotBlank(message = "Conversation title must not be blank")
        @Size(max = 255, message = "Conversation title must not exceed 255 characters")
        String title
) {}
