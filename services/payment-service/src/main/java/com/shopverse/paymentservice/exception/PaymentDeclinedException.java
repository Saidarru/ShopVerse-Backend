package com.shopverse.paymentservice.exception;

public class PaymentDeclinedException extends RuntimeException {

    private final String paymentId;
    private final String reason;

    public PaymentDeclinedException(String reason) {
        this(null, reason);
    }

    public PaymentDeclinedException(String paymentId, String reason) {
        super("Payment declined: " + reason);
        this.paymentId = paymentId;
        this.reason = reason;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getReason() {
        return reason;
    }
}
