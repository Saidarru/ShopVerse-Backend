package com.shopverse.paymentservice.dto;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(
        String paymentId,
        String orderNumber,
        Long userId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String paymentMethod,
        String providerTransactionId,
        String failureReason,
        LocalDateTime createdAt,
        String gatewayOrderId,
        String gatewayPaymentId,
        LocalDateTime paymentDeadline
) {
    public PaymentResponse(
            String paymentId,
            String orderNumber,
            Long userId,
            BigDecimal amount,
            String currency,
            PaymentStatus status,
            String paymentMethod,
            String providerTransactionId,
            String failureReason,
            LocalDateTime createdAt
    ) {
        this(
                paymentId,
                orderNumber,
                userId,
                amount,
                currency,
                status,
                paymentMethod,
                providerTransactionId,
                failureReason,
                createdAt,
                null,
                null,
                null
        );
    }

    public static PaymentResponse fromEntity(Payment payment) {
        return new PaymentResponse(
                payment.getPaymentId(),
                payment.getOrderNumber(),
                payment.getUserId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getPaymentMethod(),
                payment.getProviderTransactionId(),
                payment.getFailureReason(),
                payment.getCreatedAt(),
                payment.getGatewayOrderId(),
                payment.getGatewayPaymentId(),
                payment.getPaymentDeadline()
        );
    }
}
