package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;

public record AdminPaymentSummaryDto(
        String paymentId,
        String orderNumber,
        Long userId,
        BigDecimal amount,
        String currency,
        String status,
        String paymentMethod,
        String failureReason,
        String createdAt
) {}
