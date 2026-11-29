package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Detailed order representation for customer AI order inspection.
 * Includes line items and shipment tracking facts while preserving backward compatibility.
 */
public record OrderDetailsDto(
        String orderNumber,
        Long userId,
        String customerEmail,
        BigDecimal totalAmount,
        String currency,
        String status,
        LocalDateTime paymentDeadline,
        LocalDateTime createdAt,
        List<OrderItemDto> items,
        String shipmentStatus,
        String carrier,
        String trackingNumber,
        LocalDateTime estimatedDeliveryAt
) {
    /**
     * Backward-compatible 7-argument constructor for legacy callers and tests.
     */
    public OrderDetailsDto(
            String orderNumber,
            Long userId,
            String customerEmail,
            BigDecimal totalAmount,
            String currency,
            String status,
            LocalDateTime paymentDeadline
    ) {
        this(
                orderNumber,
                userId,
                customerEmail,
                totalAmount,
                currency,
                status,
                paymentDeadline,
                null,
                Collections.emptyList(),
                null,
                null,
                null,
                null
        );
    }
}
