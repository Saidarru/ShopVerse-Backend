package com.shopverse.cartservice.client.dto;

import java.math.BigDecimal;

public record BatchProductItemDto(
        Long id,
        String availabilityStatus,
        String name,
        String sku,
        BigDecimal price,
        Integer stockQuantity,
        String category,
        String status,
        String reason
) {
    public boolean isAvailable() {
        return "AVAILABLE".equalsIgnoreCase(availabilityStatus);
    }

    public boolean isInactive() {
        return "INACTIVE".equalsIgnoreCase(availabilityStatus);
    }

    public boolean isNotFound() {
        return "NOT_FOUND".equalsIgnoreCase(availabilityStatus);
    }
}
