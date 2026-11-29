package com.shopverse.orderservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminReasonRequest(
        @NotBlank(message = "Reason is required for this administrative action")
        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason
) {
}
