package com.shopverse.paymentservice.provider;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentSessionResult(
        String gatewayOrderId,
        BigDecimal amount,
        String currency,
        LocalDateTime paymentDeadline,
        String status,
        String failureReason
) {
    public static PaymentSessionResult success(String gatewayOrderId, BigDecimal amount, String currency, LocalDateTime deadline) {
        return new PaymentSessionResult(gatewayOrderId, amount, currency, deadline, "CREATED", null);
    }

    public static PaymentSessionResult failure(String failureReason) {
        return new PaymentSessionResult(null, null, null, null, "FAILED", failureReason);
    }

    public boolean isSuccess() {
        return gatewayOrderId != null && failureReason == null;
    }
}

