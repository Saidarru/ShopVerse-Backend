package com.shopverse.orderservice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Authoritative inter-service order details representation.
 * Enriched with line items and shipment tracking data while preserving full backward compatibility.
 */
public record InternalOrderDetailsDto(
        String orderNumber,
        Long userId,
        String customerEmail,
        BigDecimal totalAmount,
        String currency,
        String status,
        LocalDateTime paymentDeadline,
        LocalDateTime createdAt,
        List<InternalOrderItemDto> items,
        String shipmentStatus,
        String carrier,
        String trackingNumber,
        LocalDateTime estimatedDeliveryAt
) {
    /**
     * Backward-compatible constructor for existing tests and legacy callers.
     */
    public InternalOrderDetailsDto(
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
