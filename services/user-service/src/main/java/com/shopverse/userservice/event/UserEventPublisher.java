package com.shopverse.userservice.event;

/**
 * Contract for publishing user lifecycle events to message brokers or asynchronous event streams.
 */
public interface UserEventPublisher {

    /**
     * Publishes a user registered event.
     *
     * @param event internal event payload containing persisted user details
     */
    void publishUserRegistered(UserRegisteredInternalEvent event);
}

