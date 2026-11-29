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
@Table(name = "payment_webhook_events")
public class PaymentWebhookEvent {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_PROCESSED = "PROCESSED";
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, length = 100)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(name = "order_number", length = 36)
    private String orderNumber;

    @Column(name = "gateway_order_id", length = 64)
    private String gatewayOrderId;

    @Column(name = "gateway_payment_id", length = 64)
    private String gatewayPaymentId;

    @Column(name = "payload", columnDefinition = "NVARCHAR(MAX)")
    private String payload;

    @Column(name = "status", nullable = false, length = 20)
    private String status = STATUS_PROCESSED;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "next_retry_at", nullable = false)
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "processed_at", nullable = false)
    private LocalDateTime processedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected PaymentWebhookEvent() {}

    public static PaymentWebhookEvent create(String eventId, String eventType, String orderNumber, String payload) {
        return processed(eventId, eventType, orderNumber, null, null, payload);
    }

    public static PaymentWebhookEvent pending(
            String eventId,
            String eventType,
            String orderNumber,
            String gatewayOrderId,
            String gatewayPaymentId,
            String payload,
            LocalDateTime nextRetryAt,
            String initialError) {
        PaymentWebhookEvent event = new PaymentWebhookEvent();
        event.eventId = eventId;
        event.eventType = eventType;
        event.orderNumber = orderNumber;
        event.gatewayOrderId = gatewayOrderId;
        event.gatewayPaymentId = gatewayPaymentId;
        event.payload = payload;
        event.status = STATUS_PENDING;
        event.retryCount = 0;
        event.nextRetryAt = nextRetryAt != null ? nextRetryAt : LocalDateTime.now();
        event.lastError = initialError;
        event.createdAt = LocalDateTime.now();
        event.processedAt = LocalDateTime.now();
        return event;
    }

    public static PaymentWebhookEvent processed(
            String eventId,
            String eventType,
            String orderNumber,
            String gatewayOrderId,
            String gatewayPaymentId,
            String payload) {
        PaymentWebhookEvent event = new PaymentWebhookEvent();
        event.eventId = eventId;
        event.eventType = eventType;
        event.orderNumber = orderNumber;
        event.gatewayOrderId = gatewayOrderId;
        event.gatewayPaymentId = gatewayPaymentId;
        event.payload = payload;
        event.status = STATUS_PROCESSED;
        event.retryCount = 0;
        event.nextRetryAt = LocalDateTime.now();
        event.createdAt = LocalDateTime.now();
        event.processedAt = LocalDateTime.now();
        return event;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.processedAt == null) {
            this.processedAt = LocalDateTime.now();
        }
        if (this.nextRetryAt == null) {
            this.nextRetryAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = STATUS_PROCESSED;
        }
    }

    public void markProcessing(LocalDateTime deadline) {
        this.status = STATUS_PROCESSING;
        this.nextRetryAt = deadline;
    }

    public void markProcessed() {
        this.status = STATUS_PROCESSED;
        this.processedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void markPending(LocalDateTime nextRetry, String error) {
        this.status = STATUS_PENDING;
        this.nextRetryAt = nextRetry;
        this.lastError = error;
    }

    public void markFailed(String error) {
        this.status = STATUS_FAILED;
        this.lastError = error;
    }

    public void incrementRetry(int nextRetryDelaySeconds, int maxRetries, String error) {
        this.retryCount++;
        this.lastError = error;
        if (this.retryCount >= maxRetries) {
            this.status = STATUS_FAILED;
        } else {
            this.status = STATUS_PENDING;
            this.nextRetryAt = LocalDateTime.now().plusSeconds(nextRetryDelaySeconds);
        }
    }

    public Long getId() {
        return id;
    }

    public void setIdForTest(Long id) {
        this.id = id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public String getGatewayPaymentId() {
        return gatewayPaymentId;
    }

    public String getPayload() {
        return payload;
    }

    public String getStatus() {
        return status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
