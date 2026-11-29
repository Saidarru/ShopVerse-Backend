package com.shopverse.productservice.dto;

public record AdminCategorySummaryResponse(
        String category,
        long totalCount,
        long activeCount,
        long outOfStockCount
) {
    public AdminCategorySummaryResponse(String category, Long totalCount, Long activeCount, Long outOfStockCount) {
        this(
                category,
                totalCount != null ? totalCount : 0L,
                activeCount != null ? activeCount : 0L,
                outOfStockCount != null ? outOfStockCount : 0L
        );
    }
}
