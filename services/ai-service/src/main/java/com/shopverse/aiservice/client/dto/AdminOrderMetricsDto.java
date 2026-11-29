package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;
import java.util.List;

public record AdminOrderMetricsDto(
        long totalOrders,
        long pendingPaymentOrders,
        long confirmedOrders,
        long shippedOrders,
        long deliveredOrders,
        long cancelledOrders,
        long failedOrders,
        long stuckSagaCount,
        long failedRefundCount,
        List<AdminCurrencyRevenueDto> revenueByCurrency
) {
    public record AdminCurrencyRevenueDto(
            String currency,
            long orderCount,
            BigDecimal grossVolume,
            BigDecimal refundedVolume
    ) {}
}
