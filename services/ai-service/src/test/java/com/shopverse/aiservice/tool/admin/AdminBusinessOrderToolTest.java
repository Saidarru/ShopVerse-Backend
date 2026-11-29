package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.OrderServiceClient;
import com.shopverse.aiservice.client.dto.AdminOrderMetricsDto;
import com.shopverse.aiservice.client.dto.AdminRefundOutboxDto;
import com.shopverse.aiservice.client.dto.AdminSagaSummaryDto;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.client.dto.OrderItemDto;
import com.shopverse.aiservice.client.dto.OrderSummaryDto;
import com.shopverse.aiservice.exception.OrderServiceClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBusinessOrderToolTest {

    @Mock
    private OrderServiceClient orderServiceClient;

    private AdminBusinessOrderTool tool;

    @BeforeEach
    void setUp() {
        tool = new AdminBusinessOrderTool(orderServiceClient);

        // Setup security context with admin JWT
        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication auth = mock(Authentication.class);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("test-admin-jwt-token");
        when(auth.getPrincipal()).thenReturn(jwt);
        when(securityContext.getAuthentication()).thenReturn(auth);
        SecurityContextHolder.setContext(securityContext);
    }

    @Test
    @DisplayName("Should format order metrics correctly")
    void getOrderMetrics_success() {
        AdminOrderMetricsDto metrics = new AdminOrderMetricsDto(
                150L, 5L, 100L, 25L, 15L, 3L, 2L, 1L, 1L,
                List.of(new AdminOrderMetricsDto.AdminCurrencyRevenueDto("USD", 140L, BigDecimal.valueOf(45000.00), BigDecimal.valueOf(1200.00)))
        );

        when(orderServiceClient.getAdminOrderMetrics(any())).thenReturn(Optional.of(metrics));

        String result = tool.getOrderMetrics();

        assertThat(result).contains("Order Operational Metrics:");
        assertThat(result).contains("Total Orders: 150");
        assertThat(result).contains("Confirmed: 100 | Pending Payment: 5 | Shipped: 25 | Delivered: 15");
        assertThat(result).contains("Cancelled: 3 | Failed: 2");
        assertThat(result).contains("Stuck Sagas: 1 | Failed Refunds Requiring Action: 1");
        assertThat(result).contains("USD: Gross $45000.0 | Refunded $1200.0 (140 orders)");
    }

    @Test
    @DisplayName("Should search admin orders and format list")
    void searchAdminOrders_success() {
        List<OrderSummaryDto> orders = List.of(
                new OrderSummaryDto("ORD-20261118-001", "FAILED", BigDecimal.valueOf(199.99), "USD",
                        LocalDateTime.of(2026, 11, 18, 14, 30), 1, "Wireless Mouse"),
                new OrderSummaryDto("ORD-20261118-002", "CONFIRMED", BigDecimal.valueOf(999.50), "USD",
                        LocalDateTime.of(2026, 11, 18, 15, 0), 2, "Gaming Laptop")
        );

        when(orderServiceClient.searchAdminOrders(anyString(), nullable(String.class), anyInt(), any()))
                .thenReturn(orders);

        String result = tool.searchAdminOrders("FAILED", null, 5);

        assertThat(result).contains("Found 2 order(s):");
        assertThat(result).contains("Order ORD-20261118-001 | Status: FAILED | Total: 199.99 USD");
        assertThat(result).contains("Order ORD-20261118-002 | Status: CONFIRMED | Total: 999.5 USD");
    }

    @Test
    @DisplayName("Should format stuck sagas and failed refunds summary")
    void getFailedAndStuckOrdersSummary_withIssues() {
        List<AdminSagaSummaryDto> sagas = List.of(
                new AdminSagaSummaryDto("SAGA-001", "ORD-20261118-001", "PAYMENT_RESERVATION", "FAILED", "2026-11-18T12:00:00", "Payment timeout")
        );
        List<AdminRefundOutboxDto> refunds = List.of(
                new AdminRefundOutboxDto(42L, "ORD-20261117-005", BigDecimal.valueOf(89.99), "FAILED", 3, "Gateway 502", "2026-11-17T10:00:00")
        );

        when(orderServiceClient.getStuckSagas(anyInt(), any())).thenReturn(sagas);
        when(orderServiceClient.getFailedRefunds(anyInt(), any())).thenReturn(refunds);

        String result = tool.getFailedAndStuckOrdersSummary();

        assertThat(result).contains("Stuck Sagas (1):");
        assertThat(result).contains("Saga SAGA-001 | Order: ORD-20261118-001 | Step: PAYMENT_RESERVATION | Status: FAILED | Error: Payment timeout");
        assertThat(result).contains("Failed Refund Outbox (1):");
        assertThat(result).contains("Outbox ID 42 | Order: ORD-20261117-005 | Amount: $89.99 | Retries: 3 | Last Error: Gateway 502");
    }

    @Test
    @DisplayName("Should return clean status when no stuck sagas or failed refunds")
    void getFailedAndStuckOrdersSummary_healthy() {
        when(orderServiceClient.getStuckSagas(anyInt(), any())).thenReturn(Collections.emptyList());
        when(orderServiceClient.getFailedRefunds(anyInt(), any())).thenReturn(Collections.emptyList());

        String result = tool.getFailedAndStuckOrdersSummary();

        assertThat(result).contains("Stuck Sagas: None currently active (all sagas healthy).");
        assertThat(result).contains("Failed Refund Outbox: No failed refunds pending retry.");
    }

    @Test
    @DisplayName("Should retrieve full order details for admin")
    void getOrderDetailsForAdmin_success() {
        List<OrderItemDto> items = List.of(
                new OrderItemDto(101L, "MacBook Pro 16", "MBP-16", 1, BigDecimal.valueOf(2499.99), BigDecimal.valueOf(2499.99))
        );
        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-20261118-999", 42L, "customer@shopverse.io", BigDecimal.valueOf(2499.99), "USD",
                "CONFIRMED", null, LocalDateTime.of(2026, 11, 18, 10, 0),
                items, "DISPATCHED", "FedEx", "TRACK-12345", LocalDateTime.of(2026, 11, 20, 18, 0)
        );

        when(orderServiceClient.getAdminOrderDetail(anyString(), any())).thenReturn(Optional.of(details));

        String result = tool.getOrderDetailsForAdmin("ORD-20261118-999");

        assertThat(result).contains("Order Details for ORD-20261118-999:");
        assertThat(result).contains("User ID: 42 | Status: CONFIRMED");
        assertThat(result).contains("Total: 2499.99 USD");
        assertThat(result).contains("Shipment: DISPATCHED via FedEx (Tracking: TRACK-12345)");
        assertThat(result).contains("Product ID 101 | Qty: 1 | Unit Price: $2499.99 | Subtotal: $2499.99");
    }

    @Test
    @DisplayName("Should handle order service exception gracefully")
    void getOrderMetrics_handlesException() {
        when(orderServiceClient.getAdminOrderMetrics(any()))
                .thenThrow(new OrderServiceClientException("Order service unavailable"));

        String result = tool.getOrderMetrics();

        assertThat(result).contains("Unable to retrieve order metrics from Order Service: Order service unavailable");
    }
}
