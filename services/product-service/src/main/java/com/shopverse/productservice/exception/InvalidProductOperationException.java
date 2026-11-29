package com.shopverse.productservice.exception;

public class InvalidProductOperationException extends RuntimeException {

    public InvalidProductOperationException(String message) {
        super(message);
    }
}

