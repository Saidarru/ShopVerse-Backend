package com.shopverse.orderservice.shipment.entity;

public enum TrackingProcessingStatus {
    PROCESSED,
    DUPLICATE,
    IGNORED_OUT_OF_ORDER,
    REJECTED_INVALID
}
