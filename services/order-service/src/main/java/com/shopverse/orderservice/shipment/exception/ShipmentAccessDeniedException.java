package com.shopverse.orderservice.shipment.exception;

public class ShipmentAccessDeniedException extends RuntimeException {
    public ShipmentAccessDeniedException(String message) {
        super(message);
    }
}
