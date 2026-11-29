package com.shopverse.paymentservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InternalOrderDto(
        String orderNumber,
        Long userId,
        String customerEmail,
        BigDecimal totalAmount,
        String currency,
        String status,
        LocalDateTime paymentDeadline
) {
}
