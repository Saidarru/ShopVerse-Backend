package com.shopverse.paymentservice.entity;

public enum PaymentStatus {
    CREATED,
    PENDING,
    SUCCESS,
    DECLINED,
    EXPIRED,
    UNKNOWN,
    REFUND_PENDING,
    REFUNDED,
    REFUND_FAILED
}
