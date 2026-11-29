package com.shopverse.aiservice.exception;

public class PaymentServiceClientException extends RuntimeException {

    public PaymentServiceClientException(String message) {
        super(message);
    }

    public PaymentServiceClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
