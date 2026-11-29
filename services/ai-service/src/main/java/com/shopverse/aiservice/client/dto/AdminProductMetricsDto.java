package com.shopverse.aiservice.client.dto;

public record AdminProductMetricsDto(
        long totalProducts,
        long activeProducts,
        long inactiveProducts,
        long outOfStockProducts,
        long lowStockProducts,
        int lowStockThreshold,
        long totalUnitsInStock,
        long distinctCategories,
        long activeReservedUnits
) {}
