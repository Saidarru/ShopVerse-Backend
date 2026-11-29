package com.shopverse.paymentservice.exception;

public class PaymentAuthenticationException extends RuntimeException {

    public PaymentAuthenticationException(String message) {
        super(message);
    }

    public PaymentAuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}
