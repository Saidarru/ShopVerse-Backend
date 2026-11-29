package com.shopverse.aiservice.exception;

public class OrderServiceClientException extends RuntimeException {

    public OrderServiceClientException(String message) {
        super(message);
    }

    public OrderServiceClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
