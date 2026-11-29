package com.shopverse.productservice.dto;

import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Product catalogue representation")
public record ProductResponse(
        @Schema(description = "Unique product ID", example = "1")
        Long id,

        @Schema(description = "Product display name", example = "Apple iPhone 15 Pro")
        String name,

        @Schema(description = "Product description", example = "Latest titanium design with A17 Pro chip")
        String description,

        @Schema(description = "Unique SKU", example = "IPHONE-15-PRO-256")
        String sku,

        @Schema(description = "Unit price", example = "999.99")
        BigDecimal price,

        @Schema(description = "Physical inventory count", example = "50")
        Integer stockQuantity,

        @Schema(description = "Product category", example = "Smartphones")
        String category,

        @Schema(description = "Product status", example = "ACTIVE")
        ProductStatus status,

        @Schema(description = "Auditing actor who performed last change", example = "admin@shopverse.com")
        String modifiedBy,

        @Schema(description = "Creation timestamp", example = "2026-10-20T10:00:00")
        LocalDateTime createdAt,

        @Schema(description = "Last update timestamp", example = "2026-10-20T10:00:00")
        LocalDateTime updatedAt,

        @Schema(description = "Product image URL", example = "https://images.unsplash.com/photo-1695048133142-1a20484d2569")
        String imageUrl
) {

    public ProductResponse(Long id, String name, String description, String sku, BigDecimal price,
                           Integer stockQuantity, String category, ProductStatus status,
                           String modifiedBy, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, name, description, sku, price, stockQuantity, category, status, modifiedBy, createdAt, updatedAt, null);
    }

    public static ProductResponse fromEntity(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getSku(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getCategory(),
                product.getStatus(),
                product.getModifiedBy(),
                product.getCreatedAt(),
                product.getUpdatedAt(),
                product.getImageUrl()
        );
    }
}

