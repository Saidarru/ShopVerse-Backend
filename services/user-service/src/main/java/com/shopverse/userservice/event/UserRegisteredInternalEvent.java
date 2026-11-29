package com.shopverse.userservice.event;

/**
 * Spring internal application event emitted within the local service layer upon successful user creation.
 * Consumed by {@link UserRegisteredEventListener} to trigger post-transaction Kafka dispatch.
 */
public record UserRegisteredInternalEvent(
        Long userId,
        String name,
        String email
) {
}

