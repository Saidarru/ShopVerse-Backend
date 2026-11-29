package com.shopverse.paymentservice.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

public record VerifyPaymentRequest(
        String paymentId,

        String orderNumber,

        @NotBlank(message = "gatewayOrderId is required")
        String gatewayOrderId,

        @NotBlank(message = "gatewayPaymentId is required")
        String gatewayPaymentId,

        @NotBlank(message = "gatewaySignature is required")
        String gatewaySignature,

        BigDecimal amount,

        String currency,

        String status
) {
    public VerifyPaymentRequest(String orderNumber, String gatewayOrderId, String gatewayPaymentId, String gatewaySignature) {
        this(null, orderNumber, gatewayOrderId, gatewayPaymentId, gatewaySignature, null, null, null);
    }
}
