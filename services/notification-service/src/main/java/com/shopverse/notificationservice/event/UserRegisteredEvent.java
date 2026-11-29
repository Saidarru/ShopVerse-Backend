package com.shopverse.notificationservice.event;

import java.time.Instant;

/**
 * Event DTO received from the Kafka topic when a user registers.
 */
public record UserRegisteredEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        Long userId,
        String name,
        String email
) {
    public static final String EXPECTED_EVENT_TYPE = "USER_REGISTERED";

    public boolean isValid() {
        return eventId != null && !eventId.isBlank()
                && occurredAt != null
                && userId != null && userId > 0
                && name != null && !name.isBlank()
                && email != null && !email.isBlank() && email.contains("@");
    }
}

