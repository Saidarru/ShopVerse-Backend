package com.shopverse.cartservice.dto;

import com.shopverse.cartservice.entity.CartStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "Shopping cart representation")
public record CartResponse(
        @Schema(description = "Cart database primary key ID", example = "5")
        Long id,

        @Schema(description = "Owner user ID", example = "42")
        Long userId,

        @Schema(description = "Cart lifecycle status", example = "ACTIVE")
        CartStatus status,

        @Schema(description = "List of items currently in the cart")
        List<CartItemResponse> items,

        @Schema(description = "Grand subtotal of all items in cart", example = "1999.98")
        BigDecimal subtotal,

        @Schema(description = "Total number of individual items in cart", example = "2")
        Integer totalItems,

        @Schema(description = "Cart creation timestamp", example = "2026-10-31T10:00:00")
        LocalDateTime createdAt,

        @Schema(description = "Cart last update timestamp", example = "2026-10-31T10:00:00")
        LocalDateTime updatedAt
) {
}

