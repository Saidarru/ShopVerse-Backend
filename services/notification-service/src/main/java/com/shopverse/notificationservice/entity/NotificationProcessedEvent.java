package com.shopverse.notificationservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Entity tracking processed domain event IDs to guarantee persistent deduplication across service restarts.
 */
@Entity
@Table(name = "notification_processed_events")
public class NotificationProcessedEvent {

    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, length = 64, updatable = false)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 50, updatable = false)
    private String eventType;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "last_error", columnDefinition = "NVARCHAR(MAX)")
    private String lastError;

    protected NotificationProcessedEvent() {
    }

    public static NotificationProcessedEvent create(String eventId, String eventType) {
        NotificationProcessedEvent record = new NotificationProcessedEvent();
        record.eventId = eventId;
        record.eventType = eventType;
        record.status = STATUS_PROCESSING;
        record.createdAt = LocalDateTime.now();
        return record;
    }

    public void markCompleted() {
        this.status = STATUS_COMPLETED;
        this.processedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void markFailed(String error) {
        this.status = STATUS_FAILED;
        this.lastError = error;
    }

    public void markProcessing() {
        this.status = STATUS_PROCESSING;
        this.lastError = null;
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

    public String getStatus() {
        return status;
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

