package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Availability status for product batch lookup")
public enum ProductAvailabilityStatus {
    AVAILABLE,
    INACTIVE,
    NOT_FOUND
}
