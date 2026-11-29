package com.shopverse.orderservice.shipment.service;

import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentHistoryResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;

public interface ShipmentService {

    ShipmentResponse createShipmentForOrder(
            Long orderId,
            String orderNumber,
            Long userId,
            String recipientName,
            String shippingAddress,
            String carrier
    );

    ShipmentResponse getShipmentByTrackingNumber(String trackingNumber, Long currentUserId, boolean isAdmin);

    ShipmentResponse getShipmentByOrderNumber(String orderNumber, Long currentUserId, boolean isAdmin);

    ShipmentHistoryResponse getShipmentHistory(String trackingNumber, Long currentUserId, boolean isAdmin);

    ShipmentTrackingEventResponse ingestTrackingEvent(String trackingNumber, IngestTrackingEventRequest request);

    void cancelShipmentForOrder(String orderNumber, String reason);

    boolean isShipmentDispatched(String orderNumber);
}
