package com.shopverse.orderservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ReservationResponse(
        String reservationId,
        String orderNumber,
        Long productId,
        String productName,
        String sku,
        BigDecimal unitPrice,
        Integer quantity,
        String status,
        LocalDateTime expiresAt,
        LocalDateTime confirmedAt,
        LocalDateTime releasedAt,
        String releaseReason
) {
}

