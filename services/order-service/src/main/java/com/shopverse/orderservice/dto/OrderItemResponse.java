package com.shopverse.orderservice.dto;

import com.shopverse.orderservice.entity.OrderItem;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Order line item details snapshot")
public record OrderItemResponse(
        @Schema(description = "Line item database ID", example = "10")
        Long id,

        @Schema(description = "Product ID", example = "1")
        Long productId,

        @Schema(description = "Snapshot product name", example = "Apple iPhone 15 Pro")
        String productName,

        @Schema(description = "Snapshot product SKU", example = "IPHONE-15-PRO-256")
        String sku,

        @Schema(description = "Snapshot unit price", example = "999.99")
        BigDecimal unitPrice,

        @Schema(description = "Ordered quantity", example = "2")
        Integer quantity,

        @Schema(description = "Line total amount", example = "1999.98")
        BigDecimal lineTotal,

        @Schema(description = "Underlying inventory reservation ID", example = "ORD-20261026-ABCD12-P1")
        String reservationId
) {
    public static OrderItemResponse fromEntity(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getProductId(),
                item.getProductName(),
                item.getSku(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal(),
                item.getReservationId()
        );
    }
}

