package com.shopverse.paymentservice.dto;

import java.util.List;

public record AdminPaymentMetricsResponse(
        long totalPayments,
        long successPayments,
        long pendingPayments,
        long declinedPayments,
        long refundPendingPayments,
        long refundFailedPayments,
        long refundedPayments,
        List<AdminCurrencyPaymentMetricsDto> totalsByCurrency
) {
}
