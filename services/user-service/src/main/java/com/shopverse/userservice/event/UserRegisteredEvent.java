package com.shopverse.userservice.event;

import java.time.Instant;

/**
 * Public domain event published when a new user account is successfully registered and committed.
 * Contains only non-sensitive account identification fields.
 * Never includes passwords, password hashes, JWTs, or security tokens.
 */
public record UserRegisteredEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        Long userId,
        String name,
        String email
) {
    public static final String EVENT_TYPE = "USER_REGISTERED";

    public UserRegisteredEvent {
        if (eventId == null || eventId.isBlank()) {
            throw new IllegalArgumentException("eventId must not be blank");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt must not be null");
        }
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be a positive non-null ID");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email must not be blank");
        }
    }
}

