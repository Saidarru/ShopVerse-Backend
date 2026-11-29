package com.shopverse.orderservice.payment;

public record PaymentResponse(
        String transactionId,
        PaymentResult status,
        String message
) {
}

