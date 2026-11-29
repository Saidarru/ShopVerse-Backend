package com.shopverse.aiservice.client.dto;

public record AdminSagaSummaryDto(
        String sagaId,
        String orderNumber,
        String currentStep,
        String status,
        String startedAt,
        String errorMessage
) {}
