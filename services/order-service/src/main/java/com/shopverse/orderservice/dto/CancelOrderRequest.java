package com.shopverse.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Optional request payload for order cancellation")
public record CancelOrderRequest(
        @Schema(description = "Reason for order cancellation", example = "Customer requested cancellation")
        @Size(max = 255, message = "Reason cannot exceed 255 characters")
        String reason
) {
}

