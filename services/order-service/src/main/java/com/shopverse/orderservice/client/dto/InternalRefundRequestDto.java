package com.shopverse.orderservice.client.dto;

import java.math.BigDecimal;

public record InternalRefundRequestDto(
        String orderNumber,
        BigDecimal amount,
        String currency,
        String reason
) {}

