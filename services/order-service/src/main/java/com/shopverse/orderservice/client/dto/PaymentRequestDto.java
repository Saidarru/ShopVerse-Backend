package com.shopverse.orderservice.client.dto;

import java.math.BigDecimal;

public record PaymentRequestDto(
        String orderNumber,
        Long userId,
        BigDecimal amount,
        String currency,
        String paymentMethod
) {
}

