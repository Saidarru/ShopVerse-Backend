package com.shopverse.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "Order line item placement request")
public record OrderItemRequest(
        @Schema(description = "Product primary key ID", example = "1")
        @NotNull(message = "Product ID is required")
        @Positive(message = "Product ID must be a positive integer")
        Long productId,

        @Schema(description = "Quantity to purchase", example = "2")
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        @Max(value = 999, message = "Quantity cannot exceed 999")
        Integer quantity
) {
}

