package com.shopverse.cartservice.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponseDto(
        Long id,
        String orderNumber,
        Long userId,
        String customerEmail,
        String status,
        BigDecimal totalAmount,
        String currency,
        String shippingAddress,
        String billingAddress,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<OrderItemResponseDto> items,
        LocalDateTime paymentDeadline,
        String gatewayOrderId,
        Long shippingAddressId,
        Long billingAddressId,
        OrderAddressSnapshotDto shippingAddressSnapshot,
        OrderAddressSnapshotDto billingAddressSnapshot
) {
    public OrderResponseDto(
            Long id,
            String orderNumber,
            Long userId,
            String customerEmail,
            String status,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<OrderItemResponseDto> items,
            LocalDateTime paymentDeadline,
            String gatewayOrderId
    ) {
        this(
                id,
                orderNumber,
                userId,
                customerEmail,
                status,
                totalAmount,
                currency,
                shippingAddress,
                billingAddress,
                createdAt,
                updatedAt,
                items,
                paymentDeadline,
                gatewayOrderId,
                null,
                null,
                null,
                null
        );
    }

    public OrderResponseDto(
            Long id,
            String orderNumber,
            Long userId,
            String customerEmail,
            String status,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<OrderItemResponseDto> items
    ) {
        this(
                id,
                orderNumber,
                userId,
                customerEmail,
                status,
                totalAmount,
                currency,
                shippingAddress,
                billingAddress,
                createdAt,
                updatedAt,
                items,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }
}
