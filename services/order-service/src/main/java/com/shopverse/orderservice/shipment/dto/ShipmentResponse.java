package com.shopverse.orderservice.shipment.dto;

import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;

import java.time.LocalDateTime;

public record ShipmentResponse(
        Long id,
        String shipmentNumber,
        Long orderId,
        String orderNumber,
        Long userId,
        String carrier,
        String trackingNumber,
        ShipmentStatus status,
        String recipientName,
        String shippingAddress,
        LocalDateTime dispatchedAt,
        LocalDateTime estimatedDeliveryAt,
        LocalDateTime deliveredAt,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ShipmentResponse fromEntity(Shipment s) {
        return new ShipmentResponse(
                s.getId(),
                s.getShipmentNumber(),
                s.getOrderId(),
                s.getOrderNumber(),
                s.getUserId(),
                s.getCarrier(),
                s.getTrackingNumber(),
                s.getStatus(),
                s.getRecipientName(),
                s.getShippingAddress(),
                s.getDispatchedAt(),
                s.getEstimatedDeliveryAt(),
                s.getDeliveredAt(),
                s.getCancelReason(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}
