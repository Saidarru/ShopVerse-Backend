package com.shopverse.cartservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Representation of an item inside the shopping cart")
public record CartItemResponse(
        @Schema(description = "Cart item database ID", example = "10")
        Long id,

        @Schema(description = "Product primary key ID", example = "1")
        Long productId,

        @Schema(description = "Product display name", example = "Apple iPhone 15 Pro")
        String productName,

        @Schema(description = "Product SKU", example = "IPHONE-15-PRO-256")
        String sku,

        @Schema(description = "Current unit price from catalogue", example = "999.99")
        BigDecimal unitPrice,

        @Schema(description = "Selected quantity in cart", example = "2")
        Integer quantity,

        @Schema(description = "Calculated line total (unitPrice * quantity)", example = "1999.98")
        BigDecimal lineTotal,

        @Schema(description = "Available physical stock count", example = "50")
        Integer availableStock,

        @Schema(description = "Product catalogue status", example = "ACTIVE")
        String productStatus,

        @Schema(description = "Whether the item is available for purchase", example = "true")
        Boolean available,

        @Schema(description = "Reason why product is unavailable, if applicable", example = "Product is inactive")
        String unavailableReason
) {

    /**
     * Backward-compatible constructor for existing callers and tests.
     */
    public CartItemResponse(
            Long id,
            Long productId,
            String productName,
            String sku,
            BigDecimal unitPrice,
            Integer quantity,
            BigDecimal lineTotal,
            Integer availableStock,
            String productStatus
    ) {
        this(
                id,
                productId,
                productName,
                sku,
                unitPrice,
                quantity,
                lineTotal,
                availableStock,
                productStatus,
                "ACTIVE".equalsIgnoreCase(productStatus),
                "ACTIVE".equalsIgnoreCase(productStatus) ? null : "Product is not active"
        );
    }
}
