package com.shopverse.productservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Product creation payload")
public record ProductCreateRequest(
        @NotBlank(message = "Product name is required")
        @Size(max = 150, message = "Product name must not exceed 150 characters")
        @Schema(description = "Product display name", example = "Apple iPhone 15 Pro")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        @Schema(description = "Detailed product description", example = "Latest titanium design with A17 Pro chip")
        String description,

        @NotBlank(message = "SKU is required")
        @Size(min = 2, max = 100, message = "SKU must be between 2 and 100 characters")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "SKU must contain only alphanumeric characters, dashes, or underscores")
        @Schema(description = "Unique stock keeping unit", example = "IPHONE-15-PRO-256")
        String sku,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", inclusive = true, message = "Price must be greater than zero")
        @Schema(description = "Unit price in standard currency", example = "999.99")
        BigDecimal price,

        @NotNull(message = "Stock quantity is required")
        @Min(value = 0, message = "Stock quantity must be zero or greater")
        @Schema(description = "Available physical inventory count", example = "50")
        Integer stockQuantity,

        @NotBlank(message = "Category is required")
        @Size(max = 100, message = "Category must not exceed 100 characters")
        @Schema(description = "Primary product category", example = "Smartphones")
        String category,

        @Size(max = 500, message = "Image URL must not exceed 500 characters")
        @Schema(description = "Product image URL", example = "https://images.unsplash.com/photo-1695048133142-1a20484d2569")
        String imageUrl
) {
    public ProductCreateRequest(String name, String description, String sku, BigDecimal price, Integer stockQuantity, String category) {
        this(name, description, sku, price, stockQuantity, category, null);
    }
}

