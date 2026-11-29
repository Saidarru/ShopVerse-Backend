package com.shopverse.orderservice.dto;

import java.util.List;

public record AdminOrderMetricsResponse(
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
}
