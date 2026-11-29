package com.shopverse.orderservice.payment;

import java.math.BigDecimal;

public record PaymentRequest(
        String orderNumber,
        BigDecimal amount,
        String currency,
        String paymentMethod
) {
}

