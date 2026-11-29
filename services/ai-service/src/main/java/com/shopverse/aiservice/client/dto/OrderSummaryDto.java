package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Concise order summary representation for customer AI recent order inquiries.
 */
public record OrderSummaryDto(
        String orderNumber,
        String status,
        BigDecimal totalAmount,
        String currency,
        LocalDateTime createdAt,
        int itemCount,
        String itemSummary
) {
}
