package com.shopverse.cartservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "Request to add an item to the shopping cart")
public record AddToCartRequest(
        @Schema(description = "Product primary key ID", example = "1")
        @NotNull(message = "Product ID is required")
        @Positive(message = "Product ID must be a positive integer")
        Long productId,

        @Schema(description = "Quantity of the product to add", example = "2")
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        @Max(value = 999, message = "Quantity cannot exceed 999")
        Integer quantity
) {
}

