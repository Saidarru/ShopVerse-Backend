package com.shopverse.aiservice.exception;

import java.util.UUID;

public class UnauthorizedConversationAccessException extends RuntimeException {

    public UnauthorizedConversationAccessException(UUID conversationId) {
        super("Access denied: You do not own conversation with ID " + conversationId);
    }
}
