package com.shopverse.productservice.dto;

import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Individual product item result within a batch lookup")
public record BatchProductItemResponse(
        @Schema(description = "Product primary key ID", example = "1")
        Long id,

        @Schema(description = "Availability status for ordering/cart", example = "AVAILABLE")
        ProductAvailabilityStatus availabilityStatus,

        @Schema(description = "Product display name", example = "Apple iPhone 15 Pro")
        String name,

        @Schema(description = "Product SKU", example = "IPHONE-15-PRO-256")
        String sku,

        @Schema(description = "Unit price", example = "999.99")
        BigDecimal price,

        @Schema(description = "Physical inventory count", example = "50")
        Integer stockQuantity,

        @Schema(description = "Product category", example = "Smartphones")
        String category,

        @Schema(description = "Raw product status in database", example = "ACTIVE")
        ProductStatus status,

        @Schema(description = "Descriptive reason if inactive or not found", example = "Product is currently inactive")
        String reason
) {

    public static BatchProductItemResponse available(Product product) {
        return new BatchProductItemResponse(
                product.getId(),
                ProductAvailabilityStatus.AVAILABLE,
                product.getName(),
                product.getSku(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getCategory(),
                product.getStatus(),
                null
        );
    }

    public static BatchProductItemResponse inactive(Product product) {
        return new BatchProductItemResponse(
                product.getId(),
                ProductAvailabilityStatus.INACTIVE,
                product.getName(),
                product.getSku(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getCategory(),
                product.getStatus(),
                "Product is currently inactive and unavailable for purchase"
        );
    }

    public static BatchProductItemResponse notFound(Long id) {
        return new BatchProductItemResponse(
                id,
                ProductAvailabilityStatus.NOT_FOUND,
                null,
                null,
                null,
                null,
                null,
                null,
                "Product with ID " + id + " does not exist in catalogue"
        );
    }
}
