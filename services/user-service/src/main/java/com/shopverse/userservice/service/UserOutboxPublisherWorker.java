package com.shopverse.userservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.CorrelationIdFilter;
import com.shopverse.userservice.entity.UserOutbox;
import com.shopverse.userservice.event.UserRegisteredEvent;
import com.shopverse.userservice.repository.UserOutboxRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Background worker executing reliable at-least-once dispatch of pending outbox events to Apache Kafka.
 * Guarantees atomic record claiming via leases, bounded exponential backoff, and recovery of stale leases.
 */
@Component
@ConditionalOnProperty(name = "app.user.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class UserOutboxPublisherWorker {

    private static final Logger log = LoggerFactory.getLogger(UserOutboxPublisherWorker.class);

    private final UserOutboxRepository userOutboxRepository;
    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;
    private final ObjectMapper objectMapper;
    private final boolean kafkaEnabled;
    private final String topic;

    public UserOutboxPublisherWorker(
            UserOutboxRepository userOutboxRepository,
            ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider,
            ObjectMapper objectMapper,
            @Value("${app.kafka.enabled:true}") boolean kafkaEnabled,
            @Value("${app.kafka.topics.user-registered:shopverse.user.registered}") String topic) {
        this.userOutboxRepository = userOutboxRepository;
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.objectMapper = objectMapper;
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${app.user.outbox.poll-interval-ms:3000}")
    public void processUserOutbox() {
        processPendingBatch();
    }

    public int processPendingBatch() {
        if (!kafkaEnabled) {
            log.debug("Kafka publishing is disabled. Skipping user outbox sweep.");
            return 0;
        }

        KafkaTemplate<String, Object> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            log.warn("KafkaTemplate bean unavailable. Skipping user outbox sweep.");
            return 0;
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime staleThreshold = now.minusMinutes(2);

        List<UserOutbox> batch = userOutboxRepository.findReadyForDispatch(now, staleThreshold, PageRequest.of(0, 50));
        if (batch.isEmpty()) {
            return 0;
        }

        log.debug("Found {} user outbox records ready for dispatch", batch.size());
        int successCount = 0;

        for (UserOutbox candidate : batch) {
            boolean claimed = claimRecordSafely(candidate.getId(), now, now.plusMinutes(2));
            if (!claimed) {
                log.debug("User outbox id={} was claimed by another worker instance. Skipping.", candidate.getId());
                continue;
            }

            UserOutbox item = userOutboxRepository.findById(candidate.getId()).orElse(null);
            if (item == null || !UserOutbox.STATUS_PROCESSING.equals(item.getStatus())) {
                continue;
            }

            try {
                UserRegisteredEvent eventPayload = objectMapper.readValue(item.getPayload(), UserRegisteredEvent.class);
                ProducerRecord<String, Object> record = new ProducerRecord<>(topic, item.getAggregateId(), eventPayload);

                String correlationId = item.getCorrelationId();
                if (correlationId == null || correlationId.isBlank()) {
                    correlationId = UUID.randomUUID().toString();
                }
                record.headers().add(CorrelationIdFilter.CORRELATION_ID_HEADER, correlationId.getBytes(StandardCharsets.UTF_8));

                String traceId = item.getTraceId();
                if (traceId != null && !traceId.isBlank()) {
                    String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
                    record.headers().add(CorrelationIdFilter.TRACEPARENT_HEADER,
                            ("00-" + traceId + "-" + spanId + "-01").getBytes(StandardCharsets.UTF_8));
                }

                log.info("Dispatching outbox event to Kafka: outboxId={}, eventId={}, userId={}, topic={}",
                        item.getId(), item.getEventId(), item.getAggregateId(), topic);

                // Synchronously await broker acknowledgment (with 5-second timeout)
                SendResult<String, Object> sendResult = kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);

                item.markSent();
                userOutboxRepository.save(item);
                successCount++;

                log.info("Successfully delivered outbox event to Kafka: outboxId={}, eventId={}, partition={}, offset={}",
                        item.getId(), item.getEventId(),
                        sendResult.getRecordMetadata().partition(),
                        sendResult.getRecordMetadata().offset());

            } catch (Exception ex) {
                int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                String errorMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                item.markFailed(errorMsg, backoffSeconds);
                userOutboxRepository.save(item);

                log.error("Failed to publish outbox event to Kafka: outboxId={}, eventId={}, attempt={}, error={}. Next attempt in {}s",
                        item.getId(), item.getEventId(), item.getRetryCount(), errorMsg, backoffSeconds);
            }
        }

        return successCount;
    }

    private boolean claimRecordSafely(Long id, LocalDateTime now, LocalDateTime deadline) {
        try {
            return userOutboxRepository.claimRecord(id, now, deadline) > 0;
        } catch (Exception ex) {
            log.warn("Failed to claim user outbox id={}: {}", id, ex.getMessage());
            return false;
        }
    }

    private int calculateBackoffSeconds(int retryCount) {
        return Math.min(300, (int) Math.pow(2, retryCount) * 5);
    }
}

