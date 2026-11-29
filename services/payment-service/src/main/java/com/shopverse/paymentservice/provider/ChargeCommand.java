package com.shopverse.paymentservice.provider;

import java.math.BigDecimal;

public record ChargeCommand(
        String orderNumber,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String outcomeOverride
) {
}

