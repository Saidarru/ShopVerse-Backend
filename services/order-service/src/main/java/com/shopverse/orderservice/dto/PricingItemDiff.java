package com.shopverse.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Item pricing and quantity discrepancy details")
public record PricingItemDiff(
        @Schema(description = "Product primary key ID", example = "1")
        Long productId,

        @Schema(description = "Product display name", example = "Wireless Noise-Canceling Headphones")
        String productName,

        @Schema(description = "Requested quantity in the order placement", example = "2")
        Integer requestedQuantity,

        @Schema(description = "Expected quantity reviewed by customer", example = "2")
        Integer expectedQuantity,

        @Schema(description = "Customer-reviewed expected unit price", example = "99.99")
        BigDecimal expectedUnitPrice,

        @Schema(description = "Authoritative current unit price from catalogue", example = "119.99")
        BigDecimal actualUnitPrice,

        @Schema(description = "Customer-reviewed expected line total", example = "199.98")
        BigDecimal expectedLineTotal,

        @Schema(description = "Authoritative current line total", example = "239.98")
        BigDecimal actualLineTotal,

        @Schema(description = "Type of price or quantity discrepancy", example = "PRICE_INCREASED")
        String changeType
) {
}
