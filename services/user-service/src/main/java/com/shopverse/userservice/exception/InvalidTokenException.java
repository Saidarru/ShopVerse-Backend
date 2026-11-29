package com.shopverse.userservice.exception;

/**
 * Exception thrown when an invalid, expired, revoked, or compromised token is processed.
 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }

    public InvalidTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}

