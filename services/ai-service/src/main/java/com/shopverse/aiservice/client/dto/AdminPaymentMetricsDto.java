package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;
import java.util.List;

public record AdminPaymentMetricsDto(
        long totalPayments,
        long successPayments,
        long pendingPayments,
        long declinedPayments,
        long refundPendingPayments,
        long refundFailedPayments,
        long refundedPayments,
        List<AdminCurrencyPaymentMetricsDto> totalsByCurrency
) {
    public record AdminCurrencyPaymentMetricsDto(
            String currency,
            long paymentCount,
            BigDecimal capturedVolume,
            BigDecimal refundedVolume
    ) {}
}
