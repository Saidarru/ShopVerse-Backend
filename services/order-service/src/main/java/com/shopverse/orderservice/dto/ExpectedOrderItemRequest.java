package com.shopverse.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

@Schema(description = "Customer-reviewed expected item snapshot for checkout price validation")
public record ExpectedOrderItemRequest(
        @Schema(description = "Product primary key ID", example = "1")
        @NotNull(message = "Product ID is required")
        @Positive(message = "Product ID must be a positive integer")
        Long productId,

        @Schema(description = "Reviewed item quantity", example = "2")
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity,

        @Schema(description = "Customer-reviewed expected unit price", example = "99.99")
        @NotNull(message = "Expected unit price is required")
        @DecimalMin(value = "0.01", message = "Expected unit price must be greater than zero")
        BigDecimal expectedUnitPrice
) {
}
