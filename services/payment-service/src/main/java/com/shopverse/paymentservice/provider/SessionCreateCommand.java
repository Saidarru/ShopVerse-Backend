package com.shopverse.paymentservice.provider;

import java.math.BigDecimal;

public record SessionCreateCommand(
        String orderNumber,
        BigDecimal amount,
        String currency,
        Long userId,
        String customerEmail,
        String idempotencyKey
) {
}

