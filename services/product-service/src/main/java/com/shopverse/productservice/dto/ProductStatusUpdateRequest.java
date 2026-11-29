package com.shopverse.productservice.dto;

import com.shopverse.productservice.entity.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Product lifecycle status transition payload")
public record ProductStatusUpdateRequest(
        @NotNull(message = "Product status is required (ACTIVE or INACTIVE)")
        @Schema(description = "Target lifecycle status", example = "INACTIVE")
        ProductStatus status
) {}

