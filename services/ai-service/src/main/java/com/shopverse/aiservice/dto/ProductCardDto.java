package com.shopverse.aiservice.dto;

import com.shopverse.aiservice.client.dto.ProductSummaryDto;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Structured product card metadata for interactive shopping discovery in customer AI chat.
 * Contains authoritative catalog details, image reference, and stock/cart eligibility.
 */
public record ProductCardDto(
        Long id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        String currency,
        String category,
        Integer stockQuantity,
        boolean inStock,
        String imageUrl,
        boolean canAddToCart
) implements Serializable {

    public static ProductCardDto fromSummary(ProductSummaryDto p) {
        if (p == null) {
            return null;
        }
        boolean inStock = p.stockQuantity() != null && p.stockQuantity() > 0 && !"INACTIVE".equalsIgnoreCase(p.status());
        return new ProductCardDto(
                p.id(),
                p.sku(),
                p.name(),
                p.description(),
                p.price(),
                "USD",
                p.category() != null ? p.category() : "General",
                p.stockQuantity() != null ? p.stockQuantity() : 0,
                inStock,
                p.imageUrl(),
                inStock
        );
    }
}
