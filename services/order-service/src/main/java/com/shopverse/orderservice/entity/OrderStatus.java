package com.shopverse.orderservice.entity;

public enum OrderStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    PROCESSING,
    SHIPPED,
    DELIVERED,
    CANCELLATION_PENDING,
    CANCELLED
}

