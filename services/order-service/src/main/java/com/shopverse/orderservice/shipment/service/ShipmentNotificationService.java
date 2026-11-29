package com.shopverse.orderservice.shipment.service;

import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;

public interface ShipmentNotificationService {

    void notifyShipmentEvent(Shipment shipment, ShipmentStatus status, String description);
}
