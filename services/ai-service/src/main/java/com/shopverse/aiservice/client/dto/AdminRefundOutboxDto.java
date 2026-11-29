package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;

public record AdminRefundOutboxDto(
        Long id,
        String orderNumber,
        BigDecimal amount,
        String status,
        int retryCount,
        String lastError,
        String createdAt
) {}
