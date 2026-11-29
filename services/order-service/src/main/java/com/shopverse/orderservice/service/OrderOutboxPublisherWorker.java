package com.shopverse.orderservice.service;

import com.shopverse.orderservice.config.CorrelationIdFilter;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OutboxStatus;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "app.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OrderOutboxPublisherWorker {

    private static final Logger log = LoggerFactory.getLogger(OrderOutboxPublisherWorker.class);

    private final OrderOutboxRepository outboxRepository;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider;
    private final boolean kafkaEnabled;
    private final String orderCreatedTopic;
    private final String orderCancelledTopic;

    // Retired: Overloaded 4-arg constructor without @Autowired caused Spring multiple-constructor ambiguity,
    // leading Spring to search for a non-existent no-arg constructor <init>() and throwing NoSuchMethodException.
    // public OrderOutboxPublisherWorker(
    //         OrderOutboxRepository outboxRepository,
    //         ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
    //         boolean kafkaEnabled,
    //         String orderCreatedTopic) {
    //     this(outboxRepository, kafkaTemplateProvider, kafkaEnabled, orderCreatedTopic, "shopverse.order.cancelled");
    // }

    @Autowired
    public OrderOutboxPublisherWorker(
            OrderOutboxRepository outboxRepository,
            ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
            @Value("${app.kafka.enabled:true}") boolean kafkaEnabled,
            @Value("${app.kafka.topics.order-created:shopverse.order.created}") String orderCreatedTopic,
            @Value("${app.kafka.topics.order-cancelled:shopverse.order.cancelled}") String orderCancelledTopic) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.kafkaEnabled = kafkaEnabled;
        this.orderCreatedTopic = orderCreatedTopic;
        this.orderCancelledTopic = orderCancelledTopic;
    }
    
    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:5000}", initialDelayString = "${app.outbox.initial-delay-ms:5000}")
    public void processOutbox() {
        if (!kafkaEnabled) {
            return;
        }

        KafkaTemplate<String, String> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            log.warn("KafkaTemplate unavailable. Skipping outbox publishing cycle.");
            return;
        }

        List<OrderOutbox> pendingEvents = outboxRepository.findPendingEvents(
                OutboxStatus.PENDING,
                LocalDateTime.now(),
                PageRequest.of(0, 20)
        );

        if (pendingEvents.isEmpty()) {
            return;
        }

        log.info("Processing {} pending outbox event(s)", pendingEvents.size());

        for (OrderOutbox event : pendingEvents) {
            publishSingleEvent(event, kafkaTemplate);
        }
    }

    @Transactional
    public void publishSingleEvent(OrderOutbox event, KafkaTemplate<String, String> kafkaTemplate) {
        String key = event.getAggregateId();
        String payload = event.getPayload();
        String eventId = event.getEventId();

        try {
            log.info("Publishing outbox event [{}] of type {} for aggregate {}",
                    eventId, event.getEventType(), key);

            // Retired: ProducerRecord<String, String> record = new ProducerRecord<>(orderCreatedTopic, key, payload);
            // Replacement below: route dynamically to appropriate topic by event type
            String topic = "ORDER_CANCELLED".equalsIgnoreCase(event.getEventType())
                    ? orderCancelledTopic
                    : orderCreatedTopic;
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, key, payload);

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

            kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);

            event.markSent();
            outboxRepository.save(event);
            log.info("Outbox event [{}] successfully sent and marked SENT", eventId);

        } catch (Exception ex) {
            int backoffSeconds = Math.min(300, (int) Math.pow(2, event.getRetryCount()) * 5);
            log.error("Failed to publish outbox event [{}] to Kafka (attempt {}): {}. Next attempt in {} seconds.",
                    eventId, event.getRetryCount() + 1, ex.getMessage(), backoffSeconds);

            event.markFailed(ex.getMessage(), backoffSeconds);
            outboxRepository.save(event);
        }
    }
}
