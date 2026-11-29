package com.shopverse.orderservice.shipment.entity;

import com.shopverse.orderservice.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(name = "shipments")
public class Shipment extends BaseEntity {

    @Column(name = "shipment_number", nullable = false, unique = true, length = 64)
    private String shipmentNumber;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "order_number", nullable = false, unique = true, length = 36)
    private String orderNumber;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "carrier", nullable = false, length = 50)
    private String carrier;

    @Column(name = "tracking_number", nullable = false, unique = true, length = 100)
    private String trackingNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ShipmentStatus status;

    @Column(name = "recipient_name", nullable = false, length = 255)
    private String recipientName;

    @Column(name = "shipping_address", nullable = false, length = 500)
    private String shippingAddress;

    @Column(name = "dispatched_at", columnDefinition = "DATETIME")
    private LocalDateTime dispatchedAt;

    @Column(name = "estimated_delivery_at", columnDefinition = "DATETIME")
    private LocalDateTime estimatedDeliveryAt;

    @Column(name = "delivered_at", columnDefinition = "DATETIME")
    private LocalDateTime deliveredAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    protected Shipment() {
    }

    public static Shipment create(
            String shipmentNumber,
            Long orderId,
            String orderNumber,
            Long userId,
            String carrier,
            String trackingNumber,
            String recipientName,
            String shippingAddress,
            LocalDateTime estimatedDeliveryAt) {

        Shipment shipment = new Shipment();
        shipment.shipmentNumber = shipmentNumber;
        shipment.orderId = orderId;
        shipment.orderNumber = orderNumber;
        shipment.userId = userId;
        shipment.carrier = carrier;
        shipment.trackingNumber = trackingNumber;
        shipment.status = ShipmentStatus.PENDING;
        shipment.recipientName = recipientName;
        shipment.shippingAddress = shippingAddress;
        shipment.estimatedDeliveryAt = estimatedDeliveryAt;
        return shipment;
    }

    public void transitionTo(ShipmentStatus next, LocalDateTime eventTimestamp) {
        this.status = next;
        if (next == ShipmentStatus.PICKED_UP && this.dispatchedAt == null) {
            this.dispatchedAt = eventTimestamp != null ? eventTimestamp : LocalDateTime.now();
        } else if (next == ShipmentStatus.DELIVERED) {
            this.deliveredAt = eventTimestamp != null ? eventTimestamp : LocalDateTime.now();
        }
    }

    public void cancel(String reason) {
        this.status = ShipmentStatus.CANCELLED;
        this.cancelReason = reason;
    }

    public String getShipmentNumber() {
        return shipmentNumber;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getUserId() {
        return userId;
    }

    public String getCarrier() {
        return carrier;
    }

    public void setCarrier(String carrier) {
        this.carrier = carrier;
    }

    public String getTrackingNumber() {
        return trackingNumber;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getShippingAddress() {
        return shippingAddress;
    }

    public LocalDateTime getDispatchedAt() {
        return dispatchedAt;
    }

    public LocalDateTime getEstimatedDeliveryAt() {
        return estimatedDeliveryAt;
    }

    public LocalDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Long getVersion() {
        return version;
    }
}
