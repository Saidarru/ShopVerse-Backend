package com.shopverse.notificationservice.consumer;

import com.shopverse.notificationservice.config.CorrelationIdFilter;
import com.shopverse.notificationservice.event.UserRegisteredEvent;
import com.shopverse.notificationservice.service.WelcomeEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Kafka message consumer listening for UserRegistered events and triggering welcome emails.
 * Binds distributed correlation and W3C trace context to SLF4J MDC during message processing.
 */
@Component
public class UserRegisteredConsumer {

    private static final Logger log = LoggerFactory.getLogger(UserRegisteredConsumer.class);

    private final WelcomeEmailService welcomeEmailService;
    private final DeduplicationService deduplicationService;

    public UserRegisteredConsumer(
            WelcomeEmailService welcomeEmailService,
            DeduplicationService deduplicationService) {
        this.welcomeEmailService = welcomeEmailService;
        this.deduplicationService = deduplicationService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.user-registered:shopverse.user.registered}",
            groupId = "${spring.kafka.consumer.group-id:shopverse-notification-group}"
    )
    public void consume(
            @Payload(required = false) UserRegisteredEvent event,
            @Header(value = CorrelationIdFilter.CORRELATION_ID_HEADER, required = false) String correlationIdHeader,
            @Header(value = CorrelationIdFilter.TRACEPARENT_HEADER, required = false) String traceparentHeader,
            @Header(value = KafkaHeaders.RECEIVED_PARTITION, required = false) Integer partition,
            @Header(value = KafkaHeaders.OFFSET, required = false) Long offset) {

        String correlationId = (correlationIdHeader != null && !correlationIdHeader.isBlank())
                ? correlationIdHeader.trim()
                : UUID.randomUUID().toString();

        String traceId;
        String spanId;
        if (traceparentHeader != null && traceparentHeader.startsWith("00-") && traceparentHeader.length() >= 55) {
            String[] parts = traceparentHeader.split("-");
            traceId = parts[1];
            spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        } else {
            traceId = UUID.randomUUID().toString().replace("-", "");
            spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }

        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, correlationId);
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, traceId);
        MDC.put(CorrelationIdFilter.MDC_SPAN_ID, spanId);

        try {
            log.info("Received UserRegistered event from partition={} offset={} corrId={}",
                    partition != null ? partition : -1,
                    offset != null ? offset : -1,
                    correlationId);

            if (event == null) {
                log.warn("Received null message from Kafka topic. Discarding.");
                return;
            }

            if (!event.isValid()) {
                log.warn("Received malformed UserRegistered event: eventId={}, userId={}. Discarding invalid payload.",
                        event.eventId(), event.userId());
                return;
            }

            // Persistent deduplication & concurrency acquisition
            if (!deduplicationService.tryAcquire(event.eventId(), UserRegisteredEvent.EXPECTED_EVENT_TYPE)) {
                log.info("Skipping already processed or in-flight event: eventId={}, userId={}", event.eventId(), event.userId());
                return;
            }

            log.info("Processing UserRegistered event: eventId={}, userId={}", event.eventId(), event.userId());
            try {
                welcomeEmailService.sendWelcomeEmail(event);
                deduplicationService.markCompleted(event.eventId());
            } catch (Exception ex) {
                deduplicationService.markFailed(event.eventId(), ex.getMessage());
                throw ex; // Propagate for Kafka consumer bounded retry and DLT routing
            }
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_CORRELATION_ID);
            MDC.remove(CorrelationIdFilter.MDC_TRACE_ID);
            MDC.remove(CorrelationIdFilter.MDC_SPAN_ID);
            MDC.clear();
        }
    }

    public void consume(UserRegisteredEvent event) {
        consume(event, null, null, null, null);
    }
}
