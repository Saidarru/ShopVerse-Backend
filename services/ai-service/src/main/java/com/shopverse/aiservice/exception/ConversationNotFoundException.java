package com.shopverse.aiservice.exception;

import java.util.UUID;

public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException(UUID conversationId) {
        super("Conversation not found with ID: " + conversationId);
    }
}
