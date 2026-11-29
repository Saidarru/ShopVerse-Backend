package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Request to release a previously reserved product inventory item")
public record ReservationReleaseRequest(
        @Schema(description = "Reason for releasing reservation", example = "ORDER_CANCELLED")
        @Size(max = 255, message = "Reason cannot exceed 255 characters")
        String reason
) {
}

