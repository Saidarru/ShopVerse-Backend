package com.shopverse.orderservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponseDto(
        String paymentId,
        String orderNumber,
        Long userId,
        BigDecimal amount,
        String currency,
        String status,
        String paymentMethod,
        String providerTransactionId,
        String failureReason,
        String gatewayOrderId,
        String gatewayPaymentId,
        LocalDateTime paymentDeadline
) {
    public PaymentResponseDto(
            String paymentId,
            String orderNumber,
            Long userId,
            BigDecimal amount,
            String currency,
            String status,
            String paymentMethod,
            String providerTransactionId,
            String failureReason
    ) {
        this(
                paymentId,
                orderNumber,
                userId,
                amount,
                currency,
                status,
                paymentMethod,
                providerTransactionId,
                failureReason,
                null,
                null,
                null
        );
    }

    public boolean isSuccess() {
        return "SUCCESS".equalsIgnoreCase(status);
    }

    public boolean isDeclined() {
        return "DECLINED".equalsIgnoreCase(status);
    }

    public boolean isPending() {
        return "PENDING".equalsIgnoreCase(status) || "CREATED".equalsIgnoreCase(status);
    }

    public boolean isUnknown() {
        return "UNKNOWN".equalsIgnoreCase(status);
    }

    public boolean isExpired() {
        return "EXPIRED".equalsIgnoreCase(status);
    }

    public boolean isRefunded() {
        return "REFUNDED".equalsIgnoreCase(status);
    }

    public boolean isRefundPending() {
        return "REFUND_PENDING".equalsIgnoreCase(status);
    }

    public boolean isRefundFailed() {
        return "REFUND_FAILED".equalsIgnoreCase(status);
    }
}
