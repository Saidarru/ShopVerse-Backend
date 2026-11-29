package com.shopverse.productservice.dto;

public record AdminProductMetricsResponse(
        long totalProducts,
        long activeProducts,
        long inactiveProducts,
        long outOfStockProducts,
        long lowStockProducts,
        int lowStockThreshold,
        long totalUnitsInStock,
        long distinctCategories,
        long activeReservedUnits
) {
}
