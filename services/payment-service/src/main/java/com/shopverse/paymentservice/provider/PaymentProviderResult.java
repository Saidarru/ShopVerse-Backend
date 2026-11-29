package com.shopverse.paymentservice.provider;

import com.shopverse.paymentservice.entity.PaymentStatus;

public record PaymentProviderResult(
        PaymentStatus status,
        String providerTransactionId,
        String failureReason
) {
    public static PaymentProviderResult success(String providerTransactionId) {
        return new PaymentProviderResult(PaymentStatus.SUCCESS, providerTransactionId, null);
    }

    public static PaymentProviderResult declined(String failureReason) {
        return new PaymentProviderResult(PaymentStatus.DECLINED, null, failureReason);
    }

    public static PaymentProviderResult unknown(String failureReason) {
        return new PaymentProviderResult(PaymentStatus.UNKNOWN, null, failureReason);
    }
}

