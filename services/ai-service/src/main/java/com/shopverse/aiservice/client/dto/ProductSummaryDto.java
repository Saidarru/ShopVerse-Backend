package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;

public record ProductSummaryDto(
        Long id,
        String name,
        String description,
        String sku,
        BigDecimal price,
        Integer stockQuantity,
        String category,
        String status,
        String updatedAt,
        String imageUrl
) {
    public ProductSummaryDto(Long id, String name, String description, String sku,
                             BigDecimal price, Integer stockQuantity, String category,
                             String status, String updatedAt) {
        this(id, name, description, sku, price, stockQuantity, category, status, updatedAt, null);
    }
}
