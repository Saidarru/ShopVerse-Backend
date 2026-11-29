package com.shopverse.orderservice.shipment.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateShipmentRequest(
        @NotBlank(message = "Order number is required")
        String orderNumber,
        String carrier,
        String recipientName,
        String shippingAddress
) {}
