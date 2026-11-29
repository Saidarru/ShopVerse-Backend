package com.shopverse.orderservice.shipment.dto;

import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record IngestTrackingEventRequest(
        @NotBlank(message = "External event ID is required")
        String externalEventId,

        @NotNull(message = "Status is required")
        ShipmentStatus status,

        @NotNull(message = "Event timestamp is required")
        LocalDateTime eventTimestamp,

        @NotBlank(message = "Carrier is required")
        String carrier,

        String location,
        String description
) {}
