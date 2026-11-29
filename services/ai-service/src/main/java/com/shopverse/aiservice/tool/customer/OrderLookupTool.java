package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.client.OrderServiceClient;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.client.dto.OrderItemDto;
import com.shopverse.aiservice.client.dto.OrderSummaryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Controlled customer-facing read-only tools for looking up the authenticated customer's own orders.
 *
 * Security Invariants:
 * 1. Derives customer identity exclusively from the caller's SecurityContext / JWT.
 * 2. Never accepts customer ID or user ID from model arguments or caller parameters.
 * 3. Enforces dual-layer verification: forwards authenticated customer Bearer JWT to Order Service
 *    and re-verifies ownership before returning data.
 * 4. Never exposes SQL, infrastructure details, stack traces, or other customers' orders.
 */
@Component
public class OrderLookupTool {

    private static final Logger log = LoggerFactory.getLogger(OrderLookupTool.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private final OrderServiceClient orderServiceClient;

    public OrderLookupTool(OrderServiceClient orderServiceClient) {
        this.orderServiceClient = orderServiceClient;
    }

    /**
     * Retrieves recent orders for the authenticated customer.
     */
    @Tool(description = "Retrieve the authenticated customer's recent orders. Returns recent order summaries including order numbers, dates, statuses, total amounts, and item counts.")
    public String getMyRecentOrders(
            @ToolParam(description = "Maximum number of recent orders to retrieve (default is 3, maximum is 5).", required = false)
            Integer limit) {

        AuthIdentity identity = resolveCallerIdentity();
        if (identity.errorMessage() != null) {
            return identity.errorMessage();
        }

        int effectiveLimit = (limit == null || limit <= 0) ? 3 : Math.min(limit, 5);

        try {
            List<OrderSummaryDto> summaries = orderServiceClient.getRecentOrders(effectiveLimit, identity.customerJwt());
            if (summaries == null || summaries.isEmpty()) {
                return "I couldn't find any orders on your account yet.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append("Recent Orders (newest first):\n");
            for (int i = 0; i < summaries.size(); i++) {
                OrderSummaryDto s = summaries.get(i);
                String dateStr = s.createdAt() != null ? s.createdAt().format(DATE_FORMATTER) : "Unknown date";
                sb.append(String.format("%d. Order %s | Status: %s | Total: %s %s | Date: %s | Items (%d): %s\n",
                        i + 1,
                        s.orderNumber(),
                        s.status(),
                        s.totalAmount(),
                        s.currency() != null ? s.currency() : "USD",
                        dateStr,
                        s.itemCount(),
                        s.itemSummary() != null ? s.itemSummary() : "N/A"));
            }
            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve recent orders for customer [{}]: {}", identity.userId(), ex.getMessage());
            return "I'm temporarily unable to retrieve your order details. Please try again shortly.";
        }
    }

    /**
     * Retrieves the most recent order for the authenticated customer.
     */
    @Tool(description = "Retrieve the authenticated customer's most recent order, including order number, status, date, line items, and shipment tracking details if available.")
    public String getMyLatestOrder() {
        AuthIdentity identity = resolveCallerIdentity();
        if (identity.errorMessage() != null) {
            return identity.errorMessage();
        }

        try {
            Optional<OrderSummaryDto> latestOpt = orderServiceClient.getLatestOrder(identity.customerJwt());
            if (latestOpt.isEmpty()) {
                return "I couldn't find any orders on your account yet.";
            }

            String orderNumber = latestOpt.get().orderNumber();
            return fetchAndFormatOrderDetails(orderNumber, identity);
        } catch (Exception ex) {
            log.error("Failed to retrieve latest order for customer [{}]: {}", identity.userId(), ex.getMessage());
            return "I'm temporarily unable to retrieve your order details. Please try again shortly.";
        }
    }

    /**
     * Retrieves full details and line items for a specific order.
     */
    @Tool(description = "Retrieve full details and line items for a specific order belonging to the authenticated customer.")
    public String getMyOrderDetails(
            @ToolParam(description = "The unique ShopVerse order number (e.g. 'ORD-20261115-ABC123'), or 'latest' to check the most recent order.", required = true)
            String orderNumber) {

        if (orderNumber == null || orderNumber.isBlank()) {
            return "Please provide a valid order number or say 'latest' to check your latest order.";
        }

        AuthIdentity identity = resolveCallerIdentity();
        if (identity.errorMessage() != null) {
            return identity.errorMessage();
        }

        String cleanedOrderNumber = orderNumber.trim();
        if ("latest".equalsIgnoreCase(cleanedOrderNumber) || "last".equalsIgnoreCase(cleanedOrderNumber) || "recent".equalsIgnoreCase(cleanedOrderNumber)) {
            return getMyLatestOrder();
        }

        return fetchAndFormatOrderDetails(cleanedOrderNumber, identity);
    }

    /**
     * Retrieves current shipment and delivery status for a specific order.
     */
    @Tool(description = "Retrieve current shipment and fulfillment status for a specific order belonging to the authenticated customer.")
    public String getMyOrderStatus(
            @ToolParam(description = "The unique ShopVerse order number (e.g. 'ORD-20261115-ABC123'), or 'latest' to check the most recent order.", required = true)
            String orderNumber) {

        if (orderNumber == null || orderNumber.isBlank()) {
            return "Please provide a valid order number or say 'latest' to check your latest order.";
        }

        AuthIdentity identity = resolveCallerIdentity();
        if (identity.errorMessage() != null) {
            return identity.errorMessage();
        }

        String targetOrderNumber = orderNumber.trim();
        if ("latest".equalsIgnoreCase(targetOrderNumber) || "last".equalsIgnoreCase(targetOrderNumber) || "recent".equalsIgnoreCase(targetOrderNumber)) {
            Optional<OrderSummaryDto> latestOpt = orderServiceClient.getLatestOrder(identity.customerJwt());
            if (latestOpt.isEmpty()) {
                return "I couldn't find any orders on your account yet.";
            }
            targetOrderNumber = latestOpt.get().orderNumber();
        }

        try {
            Optional<OrderDetailsDto> orderOpt = orderServiceClient.getOrderDetails(targetOrderNumber, identity.customerJwt());
            if (orderOpt.isEmpty()) {
                return "I couldn't find that order in your account.";
            }

            OrderDetailsDto order = orderOpt.get();
            if (order.userId() == null || !identity.userId().equals(order.userId().toString())) {
                log.warn("Security violation: User [{}] attempted to lookup status for order [{}] owned by [{}]",
                        identity.userId(), targetOrderNumber, order.userId());
                return "I couldn't find that order in your account.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Order Status for %s:\n", order.orderNumber()));
            sb.append(String.format("- Status: %s\n", order.status()));

            if (order.carrier() != null && !order.carrier().isBlank() && order.trackingNumber() != null && !order.trackingNumber().isBlank()) {
                sb.append(String.format("- Shipment Status: %s\n", order.shipmentStatus() != null ? order.shipmentStatus() : "DISPATCHED"));
                sb.append(String.format("- Carrier: %s\n", order.carrier()));
                sb.append(String.format("- Tracking Number: %s\n", order.trackingNumber()));
                String deliveryStr = order.estimatedDeliveryAt() != null
                        ? order.estimatedDeliveryAt().format(DATE_FORMATTER)
                        : "Estimated delivery date not assigned yet";
                sb.append(String.format("- Estimated Delivery: %s", deliveryStr));
            } else {
                sb.append("- Shipment Status: In Preparation (carrier tracking not assigned yet)\n");
                sb.append("Your order is currently being prepared. A delivery estimate is not available yet.");
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve order status for order [{}] customer [{}]: {}", targetOrderNumber, identity.userId(), ex.getMessage());
            return "I'm temporarily unable to retrieve your order details. Please try again shortly.";
        }
    }

    /**
     * Preserved legacy explicit lookup tool for backward compatibility.
     */
    @Tool(description = "Look up order status and summary for a specific order number. Only returns details if the order belongs to the currently authenticated customer.")
    public String lookupOrder(
            @ToolParam(description = "The unique ShopVerse order number (e.g. 'ORD-20261115-ABC123')", required = true)
            String orderNumber) {

        if (orderNumber == null || orderNumber.isBlank()) {
            return "Please provide a valid order number.";
        }

        AuthIdentity identity = resolveCallerIdentity();
        if (identity.errorMessage() != null) {
            return identity.errorMessage();
        }

        try {
            Optional<OrderDetailsDto> orderOpt = orderServiceClient.getOrderDetails(orderNumber.trim(), identity.customerJwt());
            if (orderOpt.isEmpty()) {
                return "Order not found.";
            }

            OrderDetailsDto order = orderOpt.get();
            if (order.userId() == null || !identity.userId().equals(order.userId().toString())) {
                log.warn("Security violation: User [{}] attempted to lookup order [{}] owned by [{}]",
                        identity.userId(), orderNumber, order.userId());
                return "Order not found or does not belong to you.";
            }

            return String.format(
                    "Order Summary:\n- Order Number: %s\n- Status: %s\n- Total: %s %s\n- Customer Email: %s\n- Payment Deadline: %s",
                    order.orderNumber(),
                    order.status(),
                    order.totalAmount(),
                    order.currency() != null ? order.currency() : "USD",
                    order.customerEmail() != null ? order.customerEmail() : "N/A",
                    order.paymentDeadline() != null ? order.paymentDeadline().toString() : "N/A"
            );
        } catch (Exception ex) {
            log.error("Order lookup failed for orderNumber [{}]: {}", orderNumber, ex.getMessage());
            return "Order service is temporarily unavailable. Please try again later.";
        }
    }

    private String fetchAndFormatOrderDetails(String orderNumber, AuthIdentity identity) {
        try {
            Optional<OrderDetailsDto> orderOpt = orderServiceClient.getOrderDetails(orderNumber, identity.customerJwt());
            if (orderOpt.isEmpty()) {
                return "I couldn't find that order in your account.";
            }

            OrderDetailsDto order = orderOpt.get();
            if (order.userId() == null || !identity.userId().equals(order.userId().toString())) {
                log.warn("Security violation: User [{}] attempted to lookup order [{}] owned by [{}]",
                        identity.userId(), orderNumber, order.userId());
                return "I couldn't find that order in your account.";
            }

            StringBuilder sb = new StringBuilder();
            String dateStr = order.createdAt() != null ? order.createdAt().format(DATE_FORMATTER) : "Unknown date";
            sb.append(String.format("Order Details for %s:\n", order.orderNumber()));
            sb.append(String.format("- Date Placed: %s\n", dateStr));
            sb.append(String.format("- Status: %s\n", order.status()));
            sb.append(String.format("- Total Amount: %s %s\n", order.totalAmount(), order.currency() != null ? order.currency() : "USD"));

            List<OrderItemDto> items = order.items();
            if (items != null && !items.isEmpty()) {
                sb.append(String.format("- Items (%d):\n", items.size()));
                for (OrderItemDto item : items) {
                    sb.append(String.format("  * %s (Qty: %d, Unit Price: %s, Line Total: %s)\n",
                            item.productName(),
                            item.quantity() != null ? item.quantity() : 1,
                            item.unitPrice() != null ? item.unitPrice() : "N/A",
                            item.lineTotal() != null ? item.lineTotal() : "N/A"));
                }
            } else {
                sb.append("- Items: No line items recorded.\n");
            }

            if (order.carrier() != null && !order.carrier().isBlank() && order.trackingNumber() != null && !order.trackingNumber().isBlank()) {
                sb.append(String.format("- Shipment: %s via %s (Tracking: %s)",
                        order.shipmentStatus() != null ? order.shipmentStatus() : "DISPATCHED",
                        order.carrier(),
                        order.trackingNumber()));
                if (order.estimatedDeliveryAt() != null) {
                    sb.append(String.format(", Estimated Delivery: %s", order.estimatedDeliveryAt().format(DATE_FORMATTER)));
                }
                sb.append("\n");
            } else {
                sb.append("- Shipment: In Preparation (tracking not assigned yet)\n");
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve order details for [{}] customer [{}]: {}", orderNumber, identity.userId(), ex.getMessage());
            return "I'm temporarily unable to retrieve your order details. Please try again shortly.";
        }
    }

    private record AuthIdentity(String userId, String customerJwt, String errorMessage) {
        static AuthIdentity success(String userId, String customerJwt) {
            return new AuthIdentity(userId, customerJwt, null);
        }

        static AuthIdentity error(String message) {
            return new AuthIdentity(null, null, message);
        }
    }

    private AuthIdentity resolveCallerIdentity() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            log.warn("Unauthenticated attempt to access customer order tool");
            return AuthIdentity.error("You must be signed in to check order status.");
        }

        String currentUserId = authentication.getName();
        if (currentUserId == null || currentUserId.isBlank()) {
            return AuthIdentity.error("Authentication identity cannot be verified.");
        }

        String customerJwt = null;
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            customerJwt = jwt.getTokenValue();
        } else if (authentication instanceof JwtAuthenticationToken jat) {
            customerJwt = jat.getToken().getTokenValue();
        } else if (authentication.getCredentials() instanceof String cred && !cred.isBlank() && !"n/a".equals(cred)) {
            customerJwt = cred;
        }

        return AuthIdentity.success(currentUserId, customerJwt);
    }
}
