package com.shopverse.aiservice.client.dto;

public record AdminCategorySummaryDto(
        String category,
        long totalCount,
        long activeCount,
        long outOfStockCount
) {}
