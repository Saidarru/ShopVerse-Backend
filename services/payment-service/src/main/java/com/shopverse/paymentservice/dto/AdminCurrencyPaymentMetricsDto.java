package com.shopverse.paymentservice.dto;

import java.math.BigDecimal;

public record AdminCurrencyPaymentMetricsDto(
        String currency,
        long paymentCount,
        BigDecimal capturedVolume,
        BigDecimal refundedVolume
) {
}
