package com.shopverse.orderservice.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class MockPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentGateway.class);

    @Override
    public PaymentResponse processPayment(PaymentRequest request) {
        log.info("MockPaymentGateway: processing payment for order {} amount {} {}",
                request.orderNumber(), request.amount(), request.currency());

        String transactionId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new PaymentResponse(transactionId, PaymentResult.SUCCESS, "Mock payment processed successfully");
    }
}

