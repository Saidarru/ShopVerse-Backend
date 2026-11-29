package com.shopverse.cartservice.exception;

import org.springframework.http.HttpStatusCode;

public class OrderServiceException extends RuntimeException {

    private final HttpStatusCode statusCode;

    public OrderServiceException(HttpStatusCode statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public HttpStatusCode getStatusCode() {
        return statusCode;
    }
}

