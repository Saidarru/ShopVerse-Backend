package com.shopverse.orderservice.shipment.dto;

import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.entity.ShipmentTrackingEvent;
import com.shopverse.orderservice.shipment.entity.TrackingProcessingStatus;

import java.time.LocalDateTime;

public record ShipmentTrackingEventResponse(
        Long id,
        Long shipmentId,
        String externalEventId,
        String eventType,
        ShipmentStatus status,
        LocalDateTime eventTimestamp,
        LocalDateTime receivedAt,
        String carrier,
        String location,
        String description,
        TrackingProcessingStatus processingStatus
) {
    public static ShipmentTrackingEventResponse fromEntity(ShipmentTrackingEvent e) {
        return new ShipmentTrackingEventResponse(
                e.getId(),
                e.getShipmentId(),
                e.getExternalEventId(),
                e.getEventType(),
                e.getStatus(),
                e.getEventTimestamp(),
                e.getReceivedAt(),
                e.getCarrier(),
                e.getLocation(),
                e.getDescription(),
                e.getProcessingStatus()
        );
    }
}
