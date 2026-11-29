package com.shopverse.userservice.event;

import com.shopverse.userservice.config.CorrelationIdFilter;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Kafka implementation of {@link UserEventPublisher}.
 * Serializes {@link UserRegisteredEvent} to JSON and publishes to the configured Kafka topic
 * with distributed correlation and W3C trace context headers attached.
 * Safe against Kafka outages: send errors are logged without throwing exceptions back to the caller,
 * preserving committed user transactions.
 */
@Service
public class KafkaUserEventPublisher implements UserEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaUserEventPublisher.class);

    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;
    private final boolean kafkaEnabled;
    private final String topic;

    public KafkaUserEventPublisher(
            ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider,
            @Value("${app.kafka.enabled:true}") boolean kafkaEnabled,
            @Value("${app.kafka.topics.user-registered:shopverse.user.registered}") String topic) {
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
    }

    @Override
    public void publishUserRegistered(UserRegisteredInternalEvent event) {
        if (!kafkaEnabled) {
            log.info("Kafka publishing disabled (app.kafka.enabled=false). Skipping event for userId={}", event.userId());
            return;
        }

        KafkaTemplate<String, Object> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            log.warn("KafkaTemplate bean unavailable. Skipping event dispatch for userId={}", event.userId());
            return;
        }

        String eventId = UUID.randomUUID().toString();
        UserRegisteredEvent payload = new UserRegisteredEvent(
                eventId,
                UserRegisteredEvent.EVENT_TYPE,
                Instant.now(),
                event.userId(),
                event.name(),
                event.email()
        );

        String messageKey = String.valueOf(event.userId());
        ProducerRecord<String, Object> record = new ProducerRecord<>(topic, messageKey, payload);

        // Propagate Correlation ID and W3C traceparent headers
        String correlationId = MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        record.headers().add(CorrelationIdFilter.CORRELATION_ID_HEADER, correlationId.getBytes(StandardCharsets.UTF_8));

        String traceId = MDC.get(CorrelationIdFilter.MDC_TRACE_ID);
        if (traceId != null && !traceId.isBlank()) {
            String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            record.headers().add(CorrelationIdFilter.TRACEPARENT_HEADER,
                    ("00-" + traceId + "-" + spanId + "-01").getBytes(StandardCharsets.UTF_8));
        }

        log.info("Publishing UserRegistered event: eventId={}, userId={}, topic={}, corrId={}",
                eventId, event.userId(), topic, correlationId);

        try {
            kafkaTemplate.send(record)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to deliver UserRegistered event to Kafka: eventId={}, userId={}, topic={}, error={}",
                                    eventId, event.userId(), topic, ex.getMessage(), ex);
                        } else if (result != null) {
                            log.info("Successfully delivered UserRegistered event: eventId={}, userId={}, partition={}, offset={}",
                                    eventId, event.userId(),
                                    result.getRecordMetadata().partition(),
                                    result.getRecordMetadata().offset());
                        }
                    });
        } catch (Exception ex) {
            log.error("Synchronous error during Kafka send initiation for eventId={}, userId={}: {}",
                    eventId, event.userId(), ex.getMessage(), ex);
        }
    }
}
