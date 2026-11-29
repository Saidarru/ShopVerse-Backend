package com.shopverse.notificationservice.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.notificationservice.config.CorrelationIdFilter;
import com.shopverse.notificationservice.event.OrderCreatedEvent;
import com.shopverse.notificationservice.service.WelcomeEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.mail.MailException;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Kafka message consumer listening for OrderCreated events published by Order Service.
 * Deduplicates events and triggers HTML order confirmation email delivery.
 * Binds distributed correlation and W3C trace context to SLF4J MDC during processing.
 */
@Component
public class OrderCreatedConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderCreatedConsumer.class);

    private final WelcomeEmailService emailService;
    private final DeduplicationService deduplicationService;
    private final ObjectMapper objectMapper;

    public OrderCreatedConsumer(
            WelcomeEmailService emailService,
            DeduplicationService deduplicationService,
            ObjectMapper objectMapper) {
        this.emailService = emailService;
        this.deduplicationService = deduplicationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.order-created:shopverse.order.created}",
            groupId = "${spring.kafka.consumer.group-id:shopverse-notification-group}",
            containerFactory = "orderCreatedKafkaListenerContainerFactory"
    )
    public void consume(
            @Payload(required = false) OrderCreatedEvent event,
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
            log.info("Received OrderCreated event from partition={} offset={} corrId={}",
                    partition != null ? partition : -1,
                    offset != null ? offset : -1,
                    correlationId);

            if (event == null) {
                log.warn("Received null OrderCreated message from Kafka topic. Discarding.");
                return;
            }

            if (!event.isValid()) {
                log.warn("Received malformed or incomplete OrderCreated event: eventId={}, orderNumber={}. Discarding invalid payload.",
                        event.eventId(), event.orderNumber());
                return;
            }

            // Persistent deduplication & concurrency acquisition
            if (!deduplicationService.tryAcquire(event.eventId(), OrderCreatedEvent.EXPECTED_EVENT_TYPE)) {
                log.info("Skipping already processed or in-flight OrderCreated event: eventId={}, orderNumber={}",
                        event.eventId(), event.orderNumber());
                return;
            }

            log.info("Processing OrderCreated event: eventId={}, orderNumber={}, totalItems={}",
                    event.eventId(), event.orderNumber(), event.items() != null ? event.items().size() : 0);

            try {
                emailService.sendOrderConfirmationEmail(event);
                deduplicationService.markCompleted(event.eventId());
            } catch (Exception ex) {
                deduplicationService.markFailed(event.eventId(), ex.getMessage());
                log.error("SMTP failure sending order confirmation for order {}: {}. Kafka will retry.",
                        event.orderNumber(), ex.getMessage());
                throw ex; // Re-throw to trigger Kafka consumer bounded retry
            }
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_CORRELATION_ID);
            MDC.remove(CorrelationIdFilter.MDC_TRACE_ID);
            MDC.remove(CorrelationIdFilter.MDC_SPAN_ID);
            MDC.clear();
        }
    }

    public void consume(OrderCreatedEvent event) {
        consume(event, null, null, null, null);
    }

    /**
     * Overloaded method for processing raw JSON payloads.
     * Safely deserializes payload and delegates to {@link #consume(OrderCreatedEvent)}.
     * Discards malformed JSON without throwing unhandled exceptions.
     *
     * @param rawJson JSON string representation of OrderCreatedEvent
     */
    public void consume(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            log.warn("Received null or blank raw JSON message. Discarding.");
            return;
        }

        try {
            OrderCreatedEvent event = objectMapper.readValue(rawJson, OrderCreatedEvent.class);
            consume(event);
        } catch (Exception ex) {
            log.warn("Failed to parse raw JSON into OrderCreatedEvent. Discarding malformed message: {}", ex.getMessage());
        }
    }
}
