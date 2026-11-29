package com.shopverse.orderservice.dto;

import com.shopverse.orderservice.entity.OrderRefundOutbox;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminRefundOutboxDto(
        Long id,
        String orderNumber,
        String paymentId,
        String refundIdempotencyKey,
        BigDecimal amount,
        String currency,
        String status,
        int retryCount,
        LocalDateTime nextRetryAt,
        LocalDateTime processedAt,
        LocalDateTime createdAt,
        String lastError
) {
    public static AdminRefundOutboxDto fromEntity(OrderRefundOutbox entry) {
        return new AdminRefundOutboxDto(
                entry.getId(),
                entry.getOrderNumber(),
                entry.getPaymentId(),
                entry.getRefundIdempotencyKey(),
                entry.getAmount(),
                entry.getCurrency(),
                entry.getStatus(),
                entry.getRetryCount(),
                entry.getNextRetryAt(),
                entry.getProcessedAt(),
                entry.getCreatedAt(),
                entry.getLastError()
        );
    }
}
