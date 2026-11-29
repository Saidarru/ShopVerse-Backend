package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.OrderServiceClient;
import com.shopverse.aiservice.client.dto.AdminOrderMetricsDto;
import com.shopverse.aiservice.client.dto.AdminRefundOutboxDto;
import com.shopverse.aiservice.client.dto.AdminSagaSummaryDto;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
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
 * Administrative read-only tool providing business order telemetry, metrics,
 * stuck saga triage, and failed refund auditing to the ShopVerse Admin AI Agent.
 *
 * Strictly read-only; never mutates orders or executes arbitrary queries.
 */
@Component
public class AdminBusinessOrderTool {

    private static final Logger log = LoggerFactory.getLogger(AdminBusinessOrderTool.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final OrderServiceClient orderServiceClient;

    public AdminBusinessOrderTool(OrderServiceClient orderServiceClient) {
        this.orderServiceClient = orderServiceClient;
    }

    @Tool(description = "Retrieve aggregate order metrics: total orders, breakdown by status (pending payment, confirmed, shipped, delivered, cancelled, failed), stuck sagas, failed refunds, and gross/refunded revenue by currency.")
    public String getOrderMetrics() {
        String adminJwt = resolveAdminJwt();
        try {
            Optional<AdminOrderMetricsDto> metricsOpt = orderServiceClient.getAdminOrderMetrics(adminJwt);
            if (metricsOpt.isEmpty()) {
                return "Order metrics are currently unavailable.";
            }

            AdminOrderMetricsDto m = metricsOpt.get();
            StringBuilder sb = new StringBuilder();
            sb.append("Order Operational Metrics:\n");
            sb.append(String.format("- Total Orders: %d\n", m.totalOrders()));
            sb.append(String.format("- Confirmed: %d | Pending Payment: %d | Shipped: %d | Delivered: %d\n",
                    m.confirmedOrders(), m.pendingPaymentOrders(), m.shippedOrders(), m.deliveredOrders()));
            sb.append(String.format("- Cancelled: %d | Failed: %d\n", m.cancelledOrders(), m.failedOrders()));
            sb.append(String.format("- Stuck Sagas: %d | Failed Refunds Requiring Action: %d\n",
                    m.stuckSagaCount(), m.failedRefundCount()));

            if (m.revenueByCurrency() != null && !m.revenueByCurrency().isEmpty()) {
                sb.append("Revenue Summary by Currency:\n");
                for (AdminOrderMetricsDto.AdminCurrencyRevenueDto rev : m.revenueByCurrency()) {
                    sb.append(String.format("  * %s: Gross $%s | Refunded $%s (%d orders)\n",
                            rev.currency(), rev.grossVolume(), rev.refundedVolume(), rev.orderCount()));
                }
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve order metrics: {}", ex.getMessage());
            return "Unable to retrieve order metrics from Order Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Search recent platform orders with optional status filter (e.g. FAILED, CANCELLED, CONFIRMED, PENDING) and optional search term (order number or email). Returns up to 20 orders.")
    public String searchAdminOrders(
            @ToolParam(description = "Optional status filter (e.g. FAILED, CANCELLED, CONFIRMED, PENDING, SHIPPED, DELIVERED)", required = false)
            String status,
            @ToolParam(description = "Optional search term for customer email or order number", required = false)
            String query,
            @ToolParam(description = "Maximum orders to return (1-20, default 10)", required = false)
            Integer limit) {

        String adminJwt = resolveAdminJwt();
        int effectiveLimit = (limit == null || limit <= 0) ? 10 : Math.min(limit, 20);

        try {
            List<OrderSummaryDto> orders = orderServiceClient.searchAdminOrders(status, query, effectiveLimit, adminJwt);
            if (orders == null || orders.isEmpty()) {
                return String.format("No orders found matching criteria (status: %s, query: %s).",
                        status != null ? status : "ALL", query != null ? query : "NONE");
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Found %d order(s):\n", orders.size()));
            for (int i = 0; i < orders.size(); i++) {
                OrderSummaryDto o = orders.get(i);
                String dateStr = o.createdAt() != null ? o.createdAt().format(DATE_FORMATTER) : "N/A";
                sb.append(String.format("%d. Order %s | Status: %s | Total: %s %s | Date: %s | Items: %s\n",
                        i + 1,
                        o.orderNumber(),
                        o.status(),
                        o.totalAmount(),
                        o.currency() != null ? o.currency() : "USD",
                        dateStr,
                        o.itemSummary() != null ? o.itemSummary() : (o.itemCount() + " item(s)")));
            }
            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to search admin orders: {}", ex.getMessage());
            return "Unable to search orders from Order Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve operational summary of stuck order sagas and failed refund outbox records requiring administrative triage or intervention.")
    public String getFailedAndStuckOrdersSummary() {
        String adminJwt = resolveAdminJwt();
        try {
            List<AdminSagaSummaryDto> sagas = orderServiceClient.getStuckSagas(10, adminJwt);
            List<AdminRefundOutboxDto> refunds = orderServiceClient.getFailedRefunds(10, adminJwt);

            StringBuilder sb = new StringBuilder();
            sb.append("Triage Summary for Stuck Sagas & Failed Refunds:\n");

            if (sagas == null || sagas.isEmpty()) {
                sb.append("- Stuck Sagas: None currently active (all sagas healthy).\n");
            } else {
                sb.append(String.format("- Stuck Sagas (%d):\n", sagas.size()));
                for (AdminSagaSummaryDto s : sagas) {
                    sb.append(String.format("  * Saga %s | Order: %s | Step: %s | Status: %s | Error: %s\n",
                            s.sagaId(), s.orderNumber(), s.currentStep(), s.status(),
                            s.errorMessage() != null ? s.errorMessage() : "None"));
                }
            }

            if (refunds == null || refunds.isEmpty()) {
                sb.append("- Failed Refund Outbox: No failed refunds pending retry.\n");
            } else {
                sb.append(String.format("- Failed Refund Outbox (%d):\n", refunds.size()));
                for (AdminRefundOutboxDto r : refunds) {
                    sb.append(String.format("  * Outbox ID %d | Order: %s | Amount: $%s | Retries: %d | Last Error: %s\n",
                            r.id(), r.orderNumber(), r.amount(), r.retryCount(),
                            r.lastError() != null ? r.lastError() : "Unknown"));
                }
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve stuck sagas and failed refunds: {}", ex.getMessage());
            return "Unable to retrieve saga/refund triage data from Order Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve operational details for a specific order including status, total, shipping/carrier details, and line items.")
    public String getOrderDetailsForAdmin(
            @ToolParam(description = "ShopVerse order number (e.g. 'ORD-20261115-ABC123')", required = true)
            String orderNumber) {

        if (orderNumber == null || orderNumber.isBlank()) {
            return "Please provide an order number.";
        }

        String adminJwt = resolveAdminJwt();
        try {
            Optional<OrderDetailsDto> orderOpt = orderServiceClient.getAdminOrderDetail(orderNumber.trim(), adminJwt);
            if (orderOpt.isEmpty()) {
                return "Order [" + orderNumber + "] not found in Order Service.";
            }

            OrderDetailsDto o = orderOpt.get();
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Order Details for %s:\n", o.orderNumber()));
            sb.append(String.format("- User ID: %s | Status: %s\n", o.userId(), o.status()));
            sb.append(String.format("- Total: %s %s\n", o.totalAmount(), o.currency() != null ? o.currency() : "USD"));
            String dateStr = o.createdAt() != null ? o.createdAt().format(DATE_FORMATTER) : "N/A";
            sb.append(String.format("- Created: %s\n", dateStr));

            if (o.carrier() != null && !o.carrier().isBlank()) {
                sb.append(String.format("- Shipment: %s via %s (Tracking: %s)\n",
                        o.shipmentStatus() != null ? o.shipmentStatus() : "DISPATCHED",
                        o.carrier(), o.trackingNumber()));
            }

            if (o.items() != null && !o.items().isEmpty()) {
                sb.append("- Line Items:\n");
                for (var item : o.items()) {
                    sb.append(String.format("  * Product ID %s | Qty: %d | Unit Price: $%s | Subtotal: $%s\n",
                            item.productId(), item.quantity(), item.unitPrice(), item.lineTotal()));
                }
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve order details for [{}]: {}", orderNumber, ex.getMessage());
            return "Unable to retrieve order details from Order Service: " + ex.getMessage();
        }
    }

    private String resolveAdminJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return null;
        }
        if (auth.getPrincipal() instanceof Jwt jwt) {
            return jwt.getTokenValue();
        }
        if (auth instanceof JwtAuthenticationToken jat) {
            return jat.getToken().getTokenValue();
        }
        if (auth.getCredentials() instanceof String cred && !cred.isBlank() && !"n/a".equals(cred)) {
            return cred;
        }
        return null;
    }
}
