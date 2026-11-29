package com.shopverse.orderservice.shipment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "shipment_tracking_events")
public class ShipmentTrackingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "external_event_id", nullable = false, unique = true, length = 128)
    private String externalEventId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ShipmentStatus status;

    @Column(name = "event_timestamp", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime eventTimestamp;

    @Column(name = "received_at", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime receivedAt;

    @Column(name = "carrier", nullable = false, length = 50)
    private String carrier;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 30)
    private TrackingProcessingStatus processingStatus;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    protected ShipmentTrackingEvent() {
    }

    public static ShipmentTrackingEvent create(
            Long shipmentId,
            String externalEventId,
            String eventType,
            ShipmentStatus status,
            LocalDateTime eventTimestamp,
            String carrier,
            String location,
            String description,
            TrackingProcessingStatus processingStatus) {

        ShipmentTrackingEvent event = new ShipmentTrackingEvent();
        event.shipmentId = shipmentId;
        event.externalEventId = externalEventId;
        event.eventType = eventType;
        event.status = status;
        event.eventTimestamp = eventTimestamp;
        event.receivedAt = LocalDateTime.now();
        event.carrier = carrier;
        event.location = location;
        event.description = description;
        event.processingStatus = processingStatus;
        return event;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.receivedAt == null) {
            this.receivedAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getShipmentId() {
        return shipmentId;
    }

    public String getExternalEventId() {
        return externalEventId;
    }

    public String getEventType() {
        return eventType;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public LocalDateTime getEventTimestamp() {
        return eventTimestamp;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    public String getCarrier() {
        return carrier;
    }

    public String getLocation() {
        return location;
    }

    public String getDescription() {
        return description;
    }

    public TrackingProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
