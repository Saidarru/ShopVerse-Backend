package com.shopverse.orderservice.dto;

import com.shopverse.orderservice.entity.OrderSaga;

import java.time.LocalDateTime;

public record AdminSagaSummaryDto(
        String sagaId,
        String orderNumber,
        Long userId,
        String state,
        Integer retryCount,
        String lastError,
        LocalDateTime paymentDeadline,
        String paymentId,
        LocalDateTime updatedAt
) {
    public static AdminSagaSummaryDto fromEntity(OrderSaga saga) {
        if (saga == null) {
            return null;
        }
        return new AdminSagaSummaryDto(
                saga.getSagaId(),
                saga.getOrderNumber(),
                saga.getUserId(),
                saga.getState() != null ? saga.getState().name() : null,
                saga.getRetryCount(),
                saga.getLastError(),
                saga.getPaymentDeadline(),
                saga.getPaymentId(),
                saga.getUpdatedAt()
        );
    }
}
