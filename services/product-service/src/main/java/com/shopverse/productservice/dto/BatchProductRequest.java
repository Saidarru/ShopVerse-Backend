package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Batch product lookup request payload")
public record BatchProductRequest(
        @Schema(description = "List of product IDs to retrieve (1 to 100 items)", example = "[1, 2, 3]")
        @NotEmpty(message = "Product IDs list cannot be null or empty")
        @Size(max = 100, message = "Batch size cannot exceed 100 items")
        List<@NotNull(message = "Product ID cannot be null") @Positive(message = "Product ID must be greater than zero") Long> productIds
) {
}
