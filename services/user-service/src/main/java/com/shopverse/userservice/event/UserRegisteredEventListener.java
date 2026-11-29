package com.shopverse.userservice.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Transaction-aware listener for internal user registration domain events.
 * Direct Kafka publishing from the registration transaction has been superseded
 * by the transactional Outbox worker (UserOutboxPublisherWorker) to guarantee
 * at-least-once delivery without dual-write inconsistency risks.
 */
@Component
public class UserRegisteredEventListener {

    private static final Logger log = LoggerFactory.getLogger(UserRegisteredEventListener.class);

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserRegistered(UserRegisteredInternalEvent event) {
        log.info("Transaction committed successfully for user registration: userId={}. Outbox worker will handle reliable Kafka dispatch.", event.userId());
    }
}

