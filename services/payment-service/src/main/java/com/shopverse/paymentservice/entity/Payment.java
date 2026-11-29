package com.shopverse.paymentservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
public class Payment extends BaseEntity {

    @Column(name = "payment_id", nullable = false, unique = true, length = 64, updatable = false)
    private String paymentId;

    @Column(name = "order_number", nullable = false, unique = true, length = 36, updatable = false)
    private String orderNumber;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private PaymentStatus status;

    @Column(name = "payment_method", nullable = false, length = 50)
    private String paymentMethod;

    @Column(name = "provider_transaction_id", length = 64)
    private String providerTransactionId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "gateway_order_id", length = 64)
    private String gatewayOrderId;

    @Column(name = "gateway_payment_id", length = 64)
    private String gatewayPaymentId;

    @Column(name = "payment_deadline")
    private LocalDateTime paymentDeadline;

    @Column(name = "last_reconciled_at")
    private LocalDateTime lastReconciledAt;

    @Column(name = "refund_transaction_id", length = 64)
    private String refundTransactionId;

    @Column(name = "refund_idempotency_key", length = 100)
    private String refundIdempotencyKey;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;



    protected Payment() {
        super();
    }

    public static Payment create(
            String paymentId,
            String orderNumber,
            Long userId,
            BigDecimal amount,
            String currency,
            String paymentMethod,
            String idempotencyKey,
            PaymentStatus initialStatus) {
        return create(paymentId, orderNumber, userId, amount, currency, paymentMethod, idempotencyKey, initialStatus, null, null);
    }

    public static Payment create(
            String paymentId,
            String orderNumber,
            Long userId,
            BigDecimal amount,
            String currency,
            String paymentMethod,
            String idempotencyKey,
            PaymentStatus initialStatus,
            String gatewayOrderId,
            LocalDateTime paymentDeadline) {
        Payment payment = new Payment();
        payment.paymentId = paymentId;
        payment.orderNumber = orderNumber;
        payment.userId = userId;
        payment.amount = amount;
        payment.currency = currency != null ? currency : "USD";
        payment.paymentMethod = paymentMethod != null ? paymentMethod : "MOCK_CARD";
        payment.idempotencyKey = idempotencyKey;
        payment.status = initialStatus != null ? initialStatus : PaymentStatus.PENDING;
        payment.gatewayOrderId = gatewayOrderId;
        payment.paymentDeadline = paymentDeadline;
        return payment;
    }

    public void markSuccess(String providerTransactionId) {
        markSuccess(providerTransactionId, this.gatewayPaymentId != null ? this.gatewayPaymentId : providerTransactionId);
    }

    public void markSuccess(String providerTransactionId, String gatewayPaymentId) {
        this.status = PaymentStatus.SUCCESS;
        this.providerTransactionId = providerTransactionId;
        this.gatewayPaymentId = gatewayPaymentId;
        this.failureReason = null;
    }

    public void markDeclined(String reason) {
        this.status = PaymentStatus.DECLINED;
        this.failureReason = reason;
    }

    public void markUnknown(String reason) {
        this.status = PaymentStatus.UNKNOWN;
        this.failureReason = reason;
    }

    public void markExpired(String reason) {
        this.status = PaymentStatus.EXPIRED;
        this.failureReason = reason != null ? reason : "Payment session expired past 5-minute deadline";
    }

    public void markRefundPending() {
        this.status = PaymentStatus.REFUND_PENDING;
    }

    public void markRefunded() {
        this.status = PaymentStatus.REFUNDED;
    }

    public void markRefunded(String refundTransactionId) {
        this.status = PaymentStatus.REFUNDED;
        this.refundTransactionId = refundTransactionId;
    }

    public void markRefundFailed(String reason) {
        this.status = PaymentStatus.REFUND_FAILED;
        this.failureReason = reason;
    }

    public void recordReconciliation() {
        this.lastReconciledAt = LocalDateTime.now();
    }

    public void setLastReconciledAt(LocalDateTime lastReconciledAt) {
        this.lastReconciledAt = lastReconciledAt;
    }

    public void setGatewayOrderId(String gatewayOrderId) {
        this.gatewayOrderId = gatewayOrderId;
    }

    public void setGatewayPaymentId(String gatewayPaymentId) {
        this.gatewayPaymentId = gatewayPaymentId;
    }

    public void setPaymentDeadline(LocalDateTime paymentDeadline) {
        this.paymentDeadline = paymentDeadline;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getUserId() {
        return userId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public String getProviderTransactionId() {
        return providerTransactionId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public String getGatewayPaymentId() {
        return gatewayPaymentId;
    }

    public LocalDateTime getPaymentDeadline() {
        return paymentDeadline;
    }

    public LocalDateTime getLastReconciledAt() {
        return lastReconciledAt;
    }

    public String getRefundTransactionId() {
        return refundTransactionId;
    }

    public void setRefundTransactionId(String refundTransactionId) {
        this.refundTransactionId = refundTransactionId;
    }

    public String getRefundIdempotencyKey() {
        return refundIdempotencyKey;
    }

    public void setRefundIdempotencyKey(String refundIdempotencyKey) {
        this.refundIdempotencyKey = refundIdempotencyKey;
    }

    public Long getVersion() {
        return version;
    }
}
