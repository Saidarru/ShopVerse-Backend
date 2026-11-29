package com.shopverse.orderservice.payment;

public interface PaymentGateway {

    PaymentResponse processPayment(PaymentRequest request);
}

