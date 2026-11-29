package com.shopverse.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "order_inventory_release_outbox")
public class OrderInventoryReleaseOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, length = 36)
    private String orderNumber;

    @Column(name = "reservation_id", nullable = false, length = 64)
    private String reservationId;

    @Column(name = "release_idempotency_key", nullable = false, unique = true, length = 100)
    private String releaseIdempotencyKey;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at", nullable = false)
    private LocalDateTime nextRetryAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    protected OrderInventoryReleaseOutbox() {}

    public static OrderInventoryReleaseOutbox create(
            String orderNumber,
            String reservationId,
            String releaseIdempotencyKey,
            String reason) {
        OrderInventoryReleaseOutbox outbox = new OrderInventoryReleaseOutbox();
        outbox.orderNumber = orderNumber;
        outbox.reservationId = reservationId;
        outbox.releaseIdempotencyKey = releaseIdempotencyKey;
        outbox.reason = reason;
        outbox.status = "PENDING";
        outbox.retryCount = 0;
        outbox.nextRetryAt = LocalDateTime.now();
        outbox.createdAt = LocalDateTime.now();
        return outbox;
    }

    public void markProcessing() {
        this.status = "PROCESSING";
    }

    public void markCompleted() {
        this.status = "COMPLETED";
        this.processedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void recordFailure(String error, int backoffSeconds) {
        this.retryCount++;
        this.lastError = error != null && error.length() > 1000 ? error.substring(0, 1000) : error;
        if (this.retryCount >= 10) {
            this.status = "FAILED";
        } else {
            this.status = "PENDING";
            this.nextRetryAt = LocalDateTime.now().plusSeconds(backoffSeconds);
        }
    }

    public Long getId() {
        return id;
    }

    public void setIdForTest(Long id) {
        this.id = id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
    }

    public String getReservationId() {
        return reservationId;
    }

    public void setReservationId(String reservationId) {
        this.reservationId = reservationId;
    }

    public String getReleaseIdempotencyKey() {
        return releaseIdempotencyKey;
    }

    public void setReleaseIdempotencyKey(String releaseIdempotencyKey) {
        this.releaseIdempotencyKey = releaseIdempotencyKey;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }
}
