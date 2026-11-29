package com.shopverse.paymentservice.provider;

import java.math.BigDecimal;

public record RefundCommand(
        String paymentId,
        String providerTransactionId,
        BigDecimal amount,
        String reason
) {
}

