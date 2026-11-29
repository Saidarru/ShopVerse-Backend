package com.shopverse.notificationservice.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Event DTO received from the Kafka topic when an order is created.
 * Matches the transactional outbox payload published by Order Service.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderCreatedEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        String orderNumber,
        Long userId,
        String customerEmail,
        BigDecimal totalAmount,
        String currency,
        String shippingAddress,
        List<OrderCreatedItem> items
) {
    public static final String EXPECTED_EVENT_TYPE = "ORDER_CREATED";

    public boolean isValid() {
        return eventId != null && !eventId.isBlank()
                && orderNumber != null && !orderNumber.isBlank()
                && userId != null && userId > 0
                && customerEmail != null && !customerEmail.isBlank() && customerEmail.contains("@")
                && totalAmount != null && totalAmount.compareTo(BigDecimal.ZERO) >= 0
                && items != null && !items.isEmpty()
                && items.stream().allMatch(OrderCreatedItem::isValid);
    }
}

