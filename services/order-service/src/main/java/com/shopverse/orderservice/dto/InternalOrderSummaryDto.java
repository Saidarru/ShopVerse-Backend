package com.shopverse.orderservice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Concise order summary representation for inter-service recent orders discovery and customer AI.
 * Contains only persisted, factual order data.
 */
public record InternalOrderSummaryDto(
        String orderNumber,
        String status,
        BigDecimal totalAmount,
        String currency,
        LocalDateTime createdAt,
        int itemCount,
        String itemSummary
) {
}
