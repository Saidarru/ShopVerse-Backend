package com.shopverse.productservice.dto;

import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ReservationStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Authoritative inventory reservation snapshot and state")
public record ReservationResponse(
        @Schema(description = "Unique reservation identifier", example = "ORD-20261026-ABCD12-P1")
        String reservationId,

        @Schema(description = "Order reference number", example = "ORD-20261026-ABCD12")
        String orderNumber,

        @Schema(description = "Product primary key ID", example = "1")
        Long productId,

        @Schema(description = "Product display name snapshot", example = "Apple iPhone 15 Pro")
        String productName,

        @Schema(description = "Product SKU snapshot", example = "IPHONE-15-PRO-256")
        String sku,

        @Schema(description = "Authoritative unit price at time of reservation", example = "999.99")
        BigDecimal unitPrice,

        @Schema(description = "Reserved quantity", example = "2")
        Integer quantity,

        @Schema(description = "Reservation lifecycle status", example = "RESERVED")
        ReservationStatus status,

        @Schema(description = "Reservation expiration timestamp", example = "2026-10-26T12:00:00")
        LocalDateTime expiresAt,

        @Schema(description = "Confirmation timestamp", example = "2026-10-26T11:50:00")
        LocalDateTime confirmedAt,

        @Schema(description = "Release timestamp", example = "2026-10-26T11:55:00")
        LocalDateTime releasedAt,

        @Schema(description = "Release reason if released", example = "ORDER_CANCELLED")
        String releaseReason
) {
    public static ReservationResponse fromEntity(ProductReservation reservation) {
        return new ReservationResponse(
                reservation.getReservationId(),
                reservation.getOrderNumber(),
                reservation.resolveProductId(),
                reservation.getProductName(),
                reservation.getSku(),
                reservation.getUnitPrice(),
                reservation.getQuantity(),
                reservation.getStatus(),
                reservation.getExpiresAt(),
                reservation.getConfirmedAt(),
                reservation.getReleasedAt(),
                reservation.getReleaseReason()
        );
    }
}

