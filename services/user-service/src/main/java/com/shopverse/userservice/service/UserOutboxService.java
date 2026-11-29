package com.shopverse.userservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.CorrelationIdFilter;
import com.shopverse.userservice.entity.UserOutbox;
import com.shopverse.userservice.event.UserRegisteredEvent;
import com.shopverse.userservice.repository.UserOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Service managing transactional persistence of domain events into the User Outbox table.
 * All operations must participate in an active database transaction.
 */
@Service
public class UserOutboxService {

    private static final Logger log = LoggerFactory.getLogger(UserOutboxService.class);

    private final UserOutboxRepository userOutboxRepository;
    private final ObjectMapper objectMapper;

    public UserOutboxService(UserOutboxRepository userOutboxRepository, ObjectMapper objectMapper) {
        this.userOutboxRepository = userOutboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UserOutbox scheduleUserRegistered(Long userId, String name, String email) {
        String aggregateId = String.valueOf(userId);

        // Guard against duplicate logical events for the same user registration
        if (userOutboxRepository.existsByAggregateIdAndEventType(aggregateId, UserRegisteredEvent.EVENT_TYPE)) {
            log.info("Outbox record for UserRegistered already exists for userId={}. Skipping duplicate creation.", userId);
            return userOutboxRepository.findByEventId(aggregateId).orElse(null);
        }

        String eventId = UUID.randomUUID().toString();
        UserRegisteredEvent domainEvent = new UserRegisteredEvent(
                eventId,
                UserRegisteredEvent.EVENT_TYPE,
                Instant.now(),
                userId,
                name,
                email
        );

        String payload;
        try {
            payload = objectMapper.writeValueAsString(domainEvent);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize UserRegisteredEvent for userId={}: {}", userId, e.getMessage(), e);
            throw new IllegalStateException("Failed to serialize UserRegistered domain event", e);
        }

        String correlationId = MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID);
        String traceId = MDC.get(CorrelationIdFilter.MDC_TRACE_ID);

        UserOutbox outbox = UserOutbox.create(
                eventId,
                UserRegisteredEvent.EVENT_TYPE,
                aggregateId,
                payload,
                correlationId,
                traceId
        );

        UserOutbox saved = userOutboxRepository.save(outbox);
        log.info("Scheduled UserRegistered outbox event: id={}, eventId={}, userId={}",
                saved.getId(), saved.getEventId(), userId);
        return saved;
    }
}

