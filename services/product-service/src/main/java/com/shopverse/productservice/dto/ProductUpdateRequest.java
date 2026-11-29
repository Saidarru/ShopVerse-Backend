package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Product update payload for editable attributes")
public record ProductUpdateRequest(
        @NotBlank(message = "Product name is required")
        @Size(max = 150, message = "Product name must not exceed 150 characters")
        @Schema(description = "Updated product display name", example = "Apple iPhone 15 Pro Max")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        @Schema(description = "Updated product description", example = "Updated with enhanced zoom camera specifications")
        String description,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", inclusive = true, message = "Price must be greater than zero")
        @Schema(description = "Updated unit price", example = "1099.99")
        BigDecimal price,

        @Min(value = 0, message = "Stock quantity must be zero or greater")
        @Schema(description = "Optional updated physical inventory count; omit or pass null to preserve existing stock", example = "35")
        Integer stockQuantity,

        @NotBlank(message = "Category is required")
        @Size(max = 100, message = "Category must not exceed 100 characters")
        @Schema(description = "Updated category", example = "Smartphones")
        String category,

        @Size(max = 500, message = "Image URL must not exceed 500 characters")
        @Schema(description = "Product image URL", example = "https://images.unsplash.com/photo-1695048133142-1a20484d2569")
        String imageUrl
) {
    public ProductUpdateRequest(String name, String description, BigDecimal price, Integer stockQuantity, String category) {
        this(name, description, price, stockQuantity, category, null);
    }
}

