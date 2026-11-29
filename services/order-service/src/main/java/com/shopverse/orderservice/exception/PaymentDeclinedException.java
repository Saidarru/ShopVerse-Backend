package com.shopverse.orderservice.exception;

public class PaymentDeclinedException extends RuntimeException {

    private final String reason;

    public PaymentDeclinedException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }
}

