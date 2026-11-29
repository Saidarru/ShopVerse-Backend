package com.shopverse.productservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminStockAdjustmentRequest(
        @NotNull(message = "Stock adjustment delta is required")
        Integer delta,

        @NotBlank(message = "Stock adjustment reason is required")
        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason
) {
}
