package com.shopverse.orderservice.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

@Schema(description = "Order response representation")
public record OrderResponse(
        @Schema(description = "Database ID", example = "100")
        Long id,

        @Schema(description = "Unique human-readable order number", example = "ORD-20261026-A1B2C3")
        String orderNumber,

        @Schema(description = "User ID who placed order", example = "42")
        Long userId,

        @Schema(description = "Customer email address", example = "customer@example.com")
        String customerEmail,

        @Schema(description = "Order status", example = "CONFIRMED")
        OrderStatus status,

        @Schema(description = "Grand total amount", example = "1999.98")
        BigDecimal totalAmount,

        @Schema(description = "Currency code", example = "USD")
        String currency,

        @Schema(description = "Shipping delivery address", example = "742 Evergreen Terrace, Springfield, OR 97477")
        String shippingAddress,

        @Schema(description = "Billing address", example = "742 Evergreen Terrace, Springfield, OR 97477")
        String billingAddress,

        @Schema(description = "Order creation timestamp", example = "2026-10-26T12:00:00")
        LocalDateTime createdAt,

        @Schema(description = "Order last update timestamp", example = "2026-10-26T12:00:00")
        LocalDateTime updatedAt,

        @Schema(description = "List of ordered items")
        List<OrderItemResponse> items,

        @Schema(description = "Payment session deadline (5 minutes from creation)", example = "2026-10-26T12:05:00")
        LocalDateTime paymentDeadline,

        @Schema(description = "Razorpay order ID for frontend checkout modal", example = "order_DBJOWzybf0sJbb")
        String gatewayOrderId,

        @Schema(description = "Source saved shipping address ID if checked out using address book", example = "101")
        Long shippingAddressId,

        @Schema(description = "Source saved billing address ID if checked out using address book", example = "102")
        Long billingAddressId,

        @Schema(description = "Immutable structured shipping address snapshot captured at checkout")
        OrderAddressSnapshotDto shippingAddressSnapshot,

        @Schema(description = "Immutable structured billing address snapshot captured at checkout")
        OrderAddressSnapshotDto billingAddressSnapshot
) {
    private static final Logger log = LoggerFactory.getLogger(OrderResponse.class);
    private static final ObjectMapper SNAPSHOT_MAPPER = new ObjectMapper();

    public OrderResponse(
            Long id,
            String orderNumber,
            Long userId,
            String customerEmail,
            OrderStatus status,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<OrderItemResponse> items,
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

    public OrderResponse(
            Long id,
            String orderNumber,
            Long userId,
            String customerEmail,
            OrderStatus status,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<OrderItemResponse> items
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

    public static OrderResponse fromEntity(Order order) {
        List<OrderItemResponse> itemList = order.getItems() != null
                ? order.getItems().stream().map(OrderItemResponse::fromEntity).toList()
                : Collections.emptyList();

        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getCustomerEmail(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getCurrency(),
                order.getShippingAddress(),
                order.getBillingAddress(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                itemList,
                order.getPaymentDeadline(),
                order.getGatewayOrderId(),
                order.getShippingAddressId(),
                order.getBillingAddressId(),
                parseSnapshot(order.getShippingAddressSnapshot()),
                parseSnapshot(order.getBillingAddressSnapshot())
        );
    }

    private static OrderAddressSnapshotDto parseSnapshot(String snapshotJson) {
        if (snapshotJson == null || snapshotJson.isBlank()) {
            return null;
        }
        try {
            return SNAPSHOT_MAPPER.readValue(snapshotJson, OrderAddressSnapshotDto.class);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to deserialize order address snapshot JSON: {}", ex.getMessage());
            return null;
        }
    }
}
