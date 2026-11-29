package com.shopverse.aiservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Inbound customer chat request payload.
 *
 * @param message The natural language prompt from the customer.
 * @param conversationId Optional existing conversation UUID. If null, a new session is initialized.
 */
public record ChatRequest(
        @NotBlank(message = "Message content must not be blank.")
        @Size(max = 2000, message = "Message content exceeds maximum allowed length of 2000 characters.")
        String message,

        UUID conversationId
) {
}
