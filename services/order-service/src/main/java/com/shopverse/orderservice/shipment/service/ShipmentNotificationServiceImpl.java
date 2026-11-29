package com.shopverse.orderservice.shipment.service;

import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ShipmentNotificationServiceImpl implements ShipmentNotificationService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentNotificationServiceImpl.class);

    @Override
    public void notifyShipmentEvent(Shipment shipment, ShipmentStatus status, String description) {
        try {
            log.info("Dispatching shipment notification: orderNumber={}, trackingNumber={}, status={}, description={}",
                    shipment.getOrderNumber(), shipment.getTrackingNumber(), status, description);
            // In a full production deployment, this publishes to Kafka or dispatches via NotificationServiceClient.
            // Any transient failure here is trapped so that shipment state transitions are never rolled back.
        } catch (Exception ex) {
            log.error("Failed to dispatch shipment notification for trackingNumber={} (status={}): {}. Transaction will NOT roll back.",
                    shipment.getTrackingNumber(), status, ex.getMessage());
        }
    }
}
