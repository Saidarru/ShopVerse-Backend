package com.shopverse.orderservice.entity;

public enum SagaState {
    STARTED,
    RESERVING,
    RESERVED,
    ORDER_PERSISTED,
    PAYMENT_PENDING,
    CONFIRMING,
    COMPLETED,
    COMPENSATING,
    COMPENSATED,
    COMPENSATION_FAILED,
    FAILED,
    MANUAL_INTERVENTION
}

