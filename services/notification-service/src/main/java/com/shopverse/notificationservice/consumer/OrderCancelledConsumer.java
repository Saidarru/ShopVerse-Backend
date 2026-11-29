package com.shopverse.notificationservice.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.notificationservice.config.CorrelationIdFilter;
import com.shopverse.notificationservice.event.OrderCancelledEvent;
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
 * Kafka message consumer listening for OrderCancelled events published by Order Service.
 * Deduplicates events and triggers HTML order cancellation email delivery.
 */
@Component
public class OrderCancelledConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderCancelledConsumer.class);

    private final WelcomeEmailService emailService;
    private final DeduplicationService deduplicationService;
    private final ObjectMapper objectMapper;

    public OrderCancelledConsumer(
            WelcomeEmailService emailService,
            DeduplicationService deduplicationService,
            ObjectMapper objectMapper) {
        this.emailService = emailService;
        this.deduplicationService = deduplicationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.order-cancelled:shopverse.order.cancelled}",
            groupId = "${spring.kafka.consumer.group-id:shopverse-notification-group}",
            containerFactory = "orderCancelledKafkaListenerContainerFactory"
    )
    public void consume(
            @Payload(required = false) OrderCancelledEvent event,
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
            log.info("Received OrderCancelled event from partition={} offset={} corrId={}",
                    partition != null ? partition : -1,
                    offset != null ? offset : -1,
                    correlationId);

            if (event == null) {
                log.warn("Received null OrderCancelled message from Kafka topic. Discarding.");
                return;
            }

            if (!event.isValid()) {
                log.warn("Received malformed or incomplete OrderCancelled event: eventId={}, orderNumber={}. Discarding invalid payload.",
                        event.eventId(), event.orderNumber());
                return;
            }

            // Persistent deduplication & concurrency acquisition
            if (!deduplicationService.tryAcquire(event.eventId(), OrderCancelledEvent.EXPECTED_EVENT_TYPE)) {
                log.info("Skipping already processed or in-flight OrderCancelled event: eventId={}, orderNumber={}",
                        event.eventId(), event.orderNumber());
                return;
            }

            log.info("Processing OrderCancelled event: eventId={}, orderNumber={}, reason={}",
                    event.eventId(), event.orderNumber(), event.cancelReason());

            try {
                emailService.sendOrderCancellationEmail(event);
                deduplicationService.markCompleted(event.eventId());
            } catch (Exception ex) {
                deduplicationService.markFailed(event.eventId(), ex.getMessage());
                log.error("SMTP failure sending order cancellation email for order {}: {}. Kafka will retry.",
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

    public void consume(OrderCancelledEvent event) {
        consume(event, null, null, null, null);
    }

    public void consume(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            log.warn("Received null or blank raw JSON message. Discarding.");
            return;
        }

        try {
            OrderCancelledEvent event = objectMapper.readValue(rawJson, OrderCancelledEvent.class);
            consume(event);
        } catch (Exception ex) {
            log.warn("Failed to parse raw JSON into OrderCancelledEvent. Discarding malformed message: {}", ex.getMessage());
        }
    }
}
