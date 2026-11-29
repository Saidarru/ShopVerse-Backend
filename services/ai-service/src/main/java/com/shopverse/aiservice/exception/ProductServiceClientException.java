package com.shopverse.aiservice.exception;

/**
 * Exception thrown when communication with Product Service fails or returns an unexpected error.
 * Prevents downstream errors from masquerading as a successful empty catalogue ingestion.
 */
public class ProductServiceClientException extends RuntimeException {

    public ProductServiceClientException(String message) {
        super(message);
    }

    public ProductServiceClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
