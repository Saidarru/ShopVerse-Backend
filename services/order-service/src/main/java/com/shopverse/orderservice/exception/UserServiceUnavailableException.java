package com.shopverse.orderservice.exception;

/**
 * Thrown when User Service cannot resolve saved customer addresses during checkout due to downtime or key rejection.
 */
public class UserServiceUnavailableException extends RuntimeException {

    public UserServiceUnavailableException(String message) {
        super(message);
    }

    public UserServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
