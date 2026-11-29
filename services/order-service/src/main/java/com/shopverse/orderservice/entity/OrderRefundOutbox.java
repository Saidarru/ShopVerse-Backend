package com.shopverse.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "order_refund_outbox")
public class OrderRefundOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, length = 36)
    private String orderNumber;

    @Column(name = "payment_id", nullable = false, length = 64)
    private String paymentId;

    @Column(name = "refund_idempotency_key", nullable = false, unique = true, length = 100)
    private String refundIdempotencyKey;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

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

    protected OrderRefundOutbox() {}

    public static OrderRefundOutbox create(
            String orderNumber,
            String paymentId,
            String refundIdempotencyKey,
            BigDecimal amount,
            String currency,
            String reason) {
        OrderRefundOutbox outbox = new OrderRefundOutbox();
        outbox.orderNumber = orderNumber;
        outbox.paymentId = paymentId;
        outbox.refundIdempotencyKey = refundIdempotencyKey;
        outbox.amount = amount;
        outbox.currency = currency != null ? currency : "USD";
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

    public void markSent() {
        this.status = "SENT";
        this.processedAt = LocalDateTime.now();
        this.lastError = null;
    }

    public void recordFailure(String error, int backoffSeconds) {
        this.retryCount++;
        this.lastError = error != null && error.length() > 950 ? error.substring(0, 950) : error;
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

    public void setNextRetryAtForTest(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }


    public String getOrderNumber() {
        return orderNumber;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getRefundIdempotencyKey() {
        return refundIdempotencyKey;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getReason() {
        return reason;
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

