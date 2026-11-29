package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;

import java.math.BigDecimal;
import java.util.Optional;

public interface PaymentServiceClient {

    PaymentResponseDto processPayment(String idempotencyKey, PaymentRequestDto request, String bearerToken);

    Optional<PaymentResponseDto> getPaymentByOrderNumber(String orderNumber, String bearerToken);

    PaymentResponseDto refundPayment(String paymentId, BigDecimal amount, String reason, String bearerToken);

    PaymentResponseDto executeInternalRefund(
            String paymentId,
            String refundIdempotencyKey,
            String orderNumber,
            BigDecimal amount,
            String currency,
            String reason
    );
}
