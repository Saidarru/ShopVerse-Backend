package com.shopverse.paymentservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

@Schema(description = "Internal service request to refund a payment")
public record InternalRefundRequest(
        @NotBlank(message = "Order number is required")
        @Schema(description = "Order number associated with the payment", example = "ORD-2026-1001")
        String orderNumber,

        @NotNull(message = "Refund amount is required")
        @DecimalMin(value = "0.01", message = "Refund amount must be greater than zero")
        @Schema(description = "Amount to be refunded", example = "99.99")
        BigDecimal amount,

        @Schema(description = "Three-letter currency code", example = "USD")
        String currency,

        @Schema(description = "Reason for the internal refund", example = "Order cancelled prior to payment confirmation")
        String reason
) {}

