package com.shopverse.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Entity representing an outbox record for transactional Kafka event publishing in User Service.
 */
@Entity
@Table(name = "user_outbox")
public class UserOutbox {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_SENT = "SENT";
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, length = 64, updatable = false)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 50, updatable = false)
    private String eventType;

    @Column(name = "aggregate_id", nullable = false, length = 50, updatable = false)
    private String aggregateId;

    @Column(name = "payload", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String payload;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "last_error", columnDefinition = "NVARCHAR(MAX)")
    private String lastError;

    protected UserOutbox() {
    }

    public static UserOutbox create(
            String eventId,
            String eventType,
            String aggregateId,
            String payload,
            String correlationId,
            String traceId) {
        UserOutbox outbox = new UserOutbox();
        outbox.eventId = eventId;
        outbox.eventType = eventType;
        outbox.aggregateId = aggregateId;
        outbox.payload = payload;
        outbox.correlationId = correlationId;
        outbox.traceId = traceId;
        outbox.status = STATUS_PENDING;
        outbox.retryCount = 0;
        outbox.createdAt = LocalDateTime.now();
        outbox.nextAttemptAt = outbox.createdAt;
        return outbox;
    }

    public void markSent() {
        this.status = STATUS_SENT;
        this.processedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void markFailed(String error, int backoffSeconds) {
        this.retryCount++;
        this.lastError = error;
        if (this.retryCount >= 10) {
            this.status = STATUS_FAILED;
        } else {
            this.status = STATUS_PENDING;
            this.nextAttemptAt = LocalDateTime.now().plusSeconds(backoffSeconds);
        }
    }

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public String getPayload() {
        return payload;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getTraceId() {
        return traceId;
    }

    public String getStatus() {
        return status;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public String getLastError() {
        return lastError;
    }
}

