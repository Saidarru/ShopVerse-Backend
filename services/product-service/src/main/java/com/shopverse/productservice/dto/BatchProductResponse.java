package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Batch product lookup response payload")
public record BatchProductResponse(
        @Schema(description = "List of product lookup results matching requested IDs")
        List<BatchProductItemResponse> products
) {
}
