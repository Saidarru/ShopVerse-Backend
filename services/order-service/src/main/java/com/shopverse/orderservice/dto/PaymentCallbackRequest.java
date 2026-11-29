package com.shopverse.orderservice.dto;

import java.math.BigDecimal;

public record PaymentCallbackRequest(
        String orderNumber,
        String paymentId,
        String status,
        String gatewayPaymentId,
        String failureReason,
        BigDecimal amount,
        String currency
) {
    public PaymentCallbackRequest(
            String orderNumber,
            String paymentId,
            String status,
            String gatewayPaymentId,
            String failureReason) {
        this(orderNumber, paymentId, status, gatewayPaymentId, failureReason, null, null);
    }

    public boolean isSuccess() {
        return "SUCCESS".equalsIgnoreCase(status);
    }

    public boolean isDeclined() {
        return "DECLINED".equalsIgnoreCase(status);
    }

    public boolean isExpired() {
        return "EXPIRED".equalsIgnoreCase(status);
    }

    public boolean isUnknown() {
        return "UNKNOWN".equalsIgnoreCase(status);
    }
}
