package com.shopverse.paymentservice.provider;

import com.shopverse.paymentservice.entity.PaymentStatus;

public record PaymentStatusResult(
        PaymentStatus status,
        String gatewayOrderId,
        String gatewayPaymentId,
        String failureReason
) {
    public static PaymentStatusResult success(String gatewayOrderId, String gatewayPaymentId) {
        return new PaymentStatusResult(PaymentStatus.SUCCESS, gatewayOrderId, gatewayPaymentId, null);
    }

    public static PaymentStatusResult declined(String gatewayOrderId, String gatewayPaymentId, String reason) {
        return new PaymentStatusResult(PaymentStatus.DECLINED, gatewayOrderId, gatewayPaymentId, reason);
    }

    public static PaymentStatusResult pending(String gatewayOrderId, String gatewayPaymentId) {
        return new PaymentStatusResult(PaymentStatus.PENDING, gatewayOrderId, gatewayPaymentId, null);
    }

    public static PaymentStatusResult unknown(String gatewayOrderId, String gatewayPaymentId, String reason) {
        return new PaymentStatusResult(PaymentStatus.UNKNOWN, gatewayOrderId, gatewayPaymentId, reason);
    }
}

