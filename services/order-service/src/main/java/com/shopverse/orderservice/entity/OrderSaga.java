package com.shopverse.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "order_sagas")
public class OrderSaga extends BaseEntity {

    @Column(name = "saga_id", nullable = false, unique = true, length = 64, updatable = false)
    private String sagaId;

    @Column(name = "order_number", nullable = false, length = 36, updatable = false)
    private String orderNumber;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64, updatable = false)
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 30)
    private SagaState state;

    @Column(name = "payload", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String payload;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "payment_deadline")
    private LocalDateTime paymentDeadline;

    @Column(name = "gateway_order_id", length = 64)
    private String gatewayOrderId;

    @Column(name = "payment_id", length = 64)
    private String paymentId;

    protected OrderSaga() {
        super();
    }

    public static OrderSaga create(
            String sagaId,
            String orderNumber,
            Long userId,
            String idempotencyKey,
            String requestFingerprint,
            String payload) {
        OrderSaga saga = new OrderSaga();
        saga.sagaId = sagaId;
        saga.orderNumber = orderNumber;
        saga.userId = userId;
        saga.idempotencyKey = idempotencyKey;
        saga.requestFingerprint = requestFingerprint;
        saga.state = SagaState.STARTED;
        saga.payload = payload;
        saga.retryCount = 0;
        return saga;
    }

    public void transition(SagaState newState, String error) {
        this.state = newState;
        if (error != null) {
            this.lastError = error.length() > 1000 ? error.substring(0, 1000) : error;
        }
    }

    public void incrementRetry(String error) {
        this.retryCount++;
        if (error != null) {
            this.lastError = error.length() > 1000 ? error.substring(0, 1000) : error;
        }
    }

    public void setPaymentDeadline(LocalDateTime paymentDeadline) {
        this.paymentDeadline = paymentDeadline;
    }

    public void setGatewayOrderId(String gatewayOrderId) {
        this.gatewayOrderId = gatewayOrderId;
    }

    public String getSagaId() {
        return sagaId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getUserId() {
        return userId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestFingerprint() {
        return requestFingerprint;
    }

    public SagaState getState() {
        return state;
    }

    public String getPayload() {
        return payload;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getPaymentDeadline() {
        return paymentDeadline;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }
}
