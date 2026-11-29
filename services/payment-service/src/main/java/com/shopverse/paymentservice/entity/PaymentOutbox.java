package com.shopverse.paymentservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "payment_outbox")
public class PaymentOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "aggregate_id", nullable = false, length = 64)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "payload", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String payload;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount;

    @Column(name = "next_retry_at", nullable = false)
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    protected PaymentOutbox() {}

    public static PaymentOutbox create(String aggregateId, String eventType, String payload) {
        PaymentOutbox outbox = new PaymentOutbox();
        outbox.aggregateId = aggregateId;
        outbox.eventType = eventType;
        outbox.payload = payload;
        outbox.status = "PENDING";
        outbox.retryCount = 0;
        outbox.nextRetryAt = LocalDateTime.now();
        outbox.createdAt = LocalDateTime.now();
        return outbox;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.nextRetryAt == null) {
            this.nextRetryAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = "PENDING";
        }
        if (this.retryCount == null) {
            this.retryCount = 0;
        }
    }

    public void markProcessing() {
        this.status = "PROCESSING";
    }

    public void markPublished() {
        this.status = "SENT";
        this.publishedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void recordFailure(String error, int backoffSeconds) {
        this.retryCount++;
        if (this.retryCount >= 10) {
            this.status = "FAILED";
        } else {
            this.status = "PENDING";
            this.nextRetryAt = LocalDateTime.now().plusSeconds(backoffSeconds);
        }
        if (error != null) {
            this.lastError = error.length() > 1000 ? error.substring(0, 1000) : error;
        }
    }

    public Long getId() {
        return id;
    }

    public void setIdForTest(Long id) {
        this.id = id;
    }


    public String getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public String getStatus() {
        return status;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getPublishedAt() {
        return publishedAt;
    }
}

