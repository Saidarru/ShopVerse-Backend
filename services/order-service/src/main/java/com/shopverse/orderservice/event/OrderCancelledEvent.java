package com.shopverse.orderservice.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderCancelledEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        String orderNumber,
        Long userId,
        String customerEmail,
        BigDecimal totalAmount,
        String currency,
        String cancelReason,
        List<OrderCreatedItem> items
) {
    public static final String EVENT_TYPE = "ORDER_CANCELLED";

    public OrderCancelledEvent {
        if (eventId == null || eventId.isBlank()) {
            throw new IllegalArgumentException("eventId must not be blank");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt must not be null");
        }
        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException("orderNumber must not be blank");
        }
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be a positive non-null ID");
        }
        if (customerEmail == null || customerEmail.isBlank()) {
            throw new IllegalArgumentException("customerEmail must not be blank");
        }
        if (totalAmount == null) {
            throw new IllegalArgumentException("totalAmount must not be null");
        }
    }
}
