package com.shopverse.orderservice.client.dto;

public record ReservationRequest(
        String reservationId,
        String orderNumber,
        Long productId,
        Integer quantity,
        Integer ttlMinutes
) {
}

