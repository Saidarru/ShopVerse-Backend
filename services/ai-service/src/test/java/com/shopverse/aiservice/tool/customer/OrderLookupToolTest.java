package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.client.OrderServiceClient;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.client.dto.OrderItemDto;
import com.shopverse.aiservice.client.dto.OrderSummaryDto;
import com.shopverse.aiservice.exception.OrderServiceClientException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderLookupToolTest {

    @Mock
    private OrderServiceClient orderServiceClient;

    private OrderLookupTool tool;

    @BeforeEach
    void setUp() {
        tool = new OrderLookupTool(orderServiceClient);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateUser(String userId, String token) {
        Jwt jwt = new Jwt(
                token != null ? token : "mock-jwt-token-" + userId,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", userId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    // -------------------------------------------------------------
    // 1. getMyRecentOrders Tests
    // -------------------------------------------------------------

    @Test
    @DisplayName("getMyRecentOrders: Should format list of recent orders for authenticated customer")
    void getMyRecentOrders_authenticated_returnsRecentOrders() {
        authenticateUser("42", "token-42");

        OrderSummaryDto order1 = new OrderSummaryDto(
                "ORD-20261118-001", "CONFIRMED", BigDecimal.valueOf(149.98), "INR",
                LocalDateTime.of(2026, 11, 18, 14, 30), 3, "Wireless Mouse (x1), USB-C Cable (x2)");
        OrderSummaryDto order2 = new OrderSummaryDto(
                "ORD-20261115-002", "DELIVERED", BigDecimal.valueOf(79.99), "INR",
                LocalDateTime.of(2026, 11, 15, 10, 0), 1, "Mechanical Keyboard (x1)");

        when(orderServiceClient.getRecentOrders(eq(3), eq("token-42")))
                .thenReturn(List.of(order1, order2));

        String result = tool.getMyRecentOrders(null);

        assertThat(result).contains("Recent Orders (newest first):");
        assertThat(result).contains("1. Order ORD-20261118-001 | Status: CONFIRMED | Total: 149.98 INR");
        assertThat(result).contains("2. Order ORD-20261115-002 | Status: DELIVERED | Total: 79.99 INR");
        assertThat(result).contains("Wireless Mouse (x1), USB-C Cable (x2)");
    }

    @Test
    @DisplayName("getMyRecentOrders: Should return friendly message when no orders exist")
    void getMyRecentOrders_noOrders_returnsFriendlyMessage() {
        authenticateUser("42", "token-42");

        when(orderServiceClient.getRecentOrders(anyInt(), any()))
                .thenReturn(Collections.emptyList());

        String result = tool.getMyRecentOrders(5);

        assertThat(result).isEqualTo("I couldn't find any orders on your account yet.");
    }

    @Test
    @DisplayName("getMyRecentOrders: Should reject unauthenticated callers")
    void getMyRecentOrders_unauthenticated_returnsSignInMessage() {
        SecurityContextHolder.clearContext();

        String result = tool.getMyRecentOrders(3);

        assertThat(result).isEqualTo("You must be signed in to check order status.");
    }

    @Test
    @DisplayName("getMyRecentOrders: Should handle service exceptions gracefully")
    void getMyRecentOrders_serviceException_returnsGracefulMessage() {
        authenticateUser("42", "token-42");

        when(orderServiceClient.getRecentOrders(anyInt(), any()))
                .thenThrow(new OrderServiceClientException("Connection timeout"));

        String result = tool.getMyRecentOrders(3);

        assertThat(result).isEqualTo("I'm temporarily unable to retrieve your order details. Please try again shortly.");
    }

    // -------------------------------------------------------------
    // 2. getMyLatestOrder Tests
    // -------------------------------------------------------------

    @Test
    @DisplayName("getMyLatestOrder: Should return latest order with items and tracking facts")
    void getMyLatestOrder_authenticated_returnsFormattedDetails() {
        authenticateUser("42", "token-42");

        OrderSummaryDto latestSummary = new OrderSummaryDto(
                "ORD-LATEST-001", "CONFIRMED", BigDecimal.valueOf(149.98), "INR",
                LocalDateTime.of(2026, 11, 18, 14, 30), 2, "Mouse (x1), Cable (x1)");

        OrderItemDto item1 = new OrderItemDto(101L, "Wireless Mouse", "WM-01", 1, BigDecimal.valueOf(49.99), BigDecimal.valueOf(49.99));
        OrderItemDto item2 = new OrderItemDto(102L, "USB-C Cable", "UC-02", 1, BigDecimal.valueOf(99.99), BigDecimal.valueOf(99.99));

        OrderDetailsDto fullDetails = new OrderDetailsDto(
                "ORD-LATEST-001", 42L, "alice@example.com", BigDecimal.valueOf(149.98), "INR",
                "CONFIRMED", null, LocalDateTime.of(2026, 11, 18, 14, 30),
                List.of(item1, item2), "IN_TRANSIT", "BlueDart", "BD-777888",
                LocalDateTime.of(2026, 11, 21, 18, 0));

        when(orderServiceClient.getLatestOrder("token-42")).thenReturn(Optional.of(latestSummary));
        when(orderServiceClient.getOrderDetails("ORD-LATEST-001", "token-42")).thenReturn(Optional.of(fullDetails));

        String result = tool.getMyLatestOrder();

        assertThat(result).contains("Order Details for ORD-LATEST-001:");
        assertThat(result).contains("Status: CONFIRMED");
        assertThat(result).contains("Total Amount: 149.98 INR");
        assertThat(result).contains("Wireless Mouse (Qty: 1, Unit Price: 49.99, Line Total: 49.99)");
        assertThat(result).contains("Shipment: IN_TRANSIT via BlueDart (Tracking: BD-777888)");
    }

    @Test
    @DisplayName("getMyLatestOrder: Should return friendly message when no orders exist")
    void getMyLatestOrder_noOrders_returnsFriendlyMessage() {
        authenticateUser("42", "token-42");

        when(orderServiceClient.getLatestOrder("token-42")).thenReturn(Optional.empty());

        String result = tool.getMyLatestOrder();

        assertThat(result).isEqualTo("I couldn't find any orders on your account yet.");
    }

    // -------------------------------------------------------------
    // 3. getMyOrderDetails Tests
    // -------------------------------------------------------------

    @Test
    @DisplayName("getMyOrderDetails: Should return full line items when user owns the order")
    void getMyOrderDetails_ownerMatch_returnsFullItems() {
        authenticateUser("42", "token-42");

        OrderItemDto item = new OrderItemDto(201L, "4K Monitor", "MON-4K", 1, BigDecimal.valueOf(299.99), BigDecimal.valueOf(299.99));
        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-20261118-SPECIFIC", 42L, "alice@example.com", BigDecimal.valueOf(299.99), "INR",
                "CONFIRMED", null, LocalDateTime.of(2026, 11, 18, 10, 0),
                List.of(item), null, null, null, null);

        when(orderServiceClient.getOrderDetails("ORD-20261118-SPECIFIC", "token-42"))
                .thenReturn(Optional.of(details));

        String result = tool.getMyOrderDetails("ORD-20261118-SPECIFIC");

        assertThat(result).contains("Order Details for ORD-20261118-SPECIFIC:");
        assertThat(result).contains("4K Monitor (Qty: 1, Unit Price: 299.99, Line Total: 299.99)");
        assertThat(result).contains("Shipment: In Preparation (tracking not assigned yet)");
    }

    @Test
    @DisplayName("getMyOrderDetails: Resolves 'latest' keyword to most recent order")
    void getMyOrderDetails_latestKeyword_resolvesLatestOrder() {
        authenticateUser("42", "token-42");

        OrderSummaryDto latestSummary = new OrderSummaryDto(
                "ORD-RESOLVED-LATEST", "CONFIRMED", BigDecimal.valueOf(50.00), "USD",
                LocalDateTime.of(2026, 11, 18, 11, 0), 1, "Item (x1)");
        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-RESOLVED-LATEST", 42L, "alice@example.com", BigDecimal.valueOf(50.00), "USD",
                "CONFIRMED", null, LocalDateTime.of(2026, 11, 18, 11, 0),
                Collections.emptyList(), null, null, null, null);

        when(orderServiceClient.getLatestOrder("token-42")).thenReturn(Optional.of(latestSummary));
        when(orderServiceClient.getOrderDetails("ORD-RESOLVED-LATEST", "token-42")).thenReturn(Optional.of(details));

        String result = tool.getMyOrderDetails("latest");

        assertThat(result).contains("Order Details for ORD-RESOLVED-LATEST:");
    }

    @Test
    @DisplayName("getMyOrderDetails: Refuses access when customer attempts to inspect another customer's order")
    void getMyOrderDetails_ownerMismatch_returnsInaccessibleMessage() {
        authenticateUser("42", "token-42");

        OrderDetailsDto victimOrder = new OrderDetailsDto(
                "ORD-VICTIM-99", 99L, "victim@example.com", BigDecimal.valueOf(1000.00), "USD",
                "CONFIRMED", null, LocalDateTime.now(), Collections.emptyList(), null, null, null, null);

        when(orderServiceClient.getOrderDetails("ORD-VICTIM-99", "token-42")).thenReturn(Optional.of(victimOrder));

        String result = tool.getMyOrderDetails("ORD-VICTIM-99");

        assertThat(result).isEqualTo("I couldn't find that order in your account.");
    }

    @Test
    @DisplayName("getMyOrderDetails: Should validate blank order number")
    void getMyOrderDetails_blank_returnsValidationMessage() {
        String result = tool.getMyOrderDetails("   ");
        assertThat(result).isEqualTo("Please provide a valid order number or say 'latest' to check your latest order.");
    }

    // -------------------------------------------------------------
    // 4. getMyOrderStatus Tests
    // -------------------------------------------------------------

    @Test
    @DisplayName("getMyOrderStatus: Should return tracking information when order has shipped")
    void getMyOrderStatus_shippedWithTracking_returnsTracking() {
        authenticateUser("42", "token-42");

        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-SHIPPED-01", 42L, "alice@example.com", BigDecimal.valueOf(89.00), "INR",
                "SHIPPED", null, LocalDateTime.now(), Collections.emptyList(),
                "IN_TRANSIT", "BlueDart", "BD-TRACK-999",
                LocalDateTime.of(2026, 11, 22, 18, 0));

        when(orderServiceClient.getOrderDetails("ORD-SHIPPED-01", "token-42")).thenReturn(Optional.of(details));

        String result = tool.getMyOrderStatus("ORD-SHIPPED-01");

        assertThat(result).contains("Order Status for ORD-SHIPPED-01:");
        assertThat(result).contains("Status: SHIPPED");
        assertThat(result).contains("Shipment Status: IN_TRANSIT");
        assertThat(result).contains("Carrier: BlueDart");
        assertThat(result).contains("Tracking Number: BD-TRACK-999");
        assertThat(result).contains("Estimated Delivery: 22 Nov 2026");
    }

    @Test
    @DisplayName("getMyOrderStatus: Should return honest preparation status when shipment has no tracking")
    void getMyOrderStatus_unshipped_returnsNoEstimateMessage() {
        authenticateUser("42", "token-42");

        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-PREPARING-01", 42L, "alice@example.com", BigDecimal.valueOf(89.00), "INR",
                "CONFIRMED", null, LocalDateTime.now(), Collections.emptyList(),
                null, null, null, null);

        when(orderServiceClient.getOrderDetails("ORD-PREPARING-01", "token-42")).thenReturn(Optional.of(details));

        String result = tool.getMyOrderStatus("ORD-PREPARING-01");

        assertThat(result).contains("Order Status for ORD-PREPARING-01:");
        assertThat(result).contains("Shipment Status: In Preparation (carrier tracking not assigned yet)");
        assertThat(result).contains("Your order is currently being prepared. A delivery estimate is not available yet.");
    }

    @Test
    @DisplayName("getMyOrderStatus: Resolves 'latest' keyword to most recent order status")
    void getMyOrderStatus_latestKeyword_resolvesLatest() {
        authenticateUser("42", "token-42");

        OrderSummaryDto latestSummary = new OrderSummaryDto(
                "ORD-LATEST-SHIP", "CONFIRMED", BigDecimal.valueOf(50.00), "USD",
                LocalDateTime.now(), 1, "Item (x1)");
        OrderDetailsDto details = new OrderDetailsDto(
                "ORD-LATEST-SHIP", 42L, "alice@example.com", BigDecimal.valueOf(50.00), "USD",
                "CONFIRMED", null, LocalDateTime.now(), Collections.emptyList(),
                null, null, null, null);

        when(orderServiceClient.getLatestOrder("token-42")).thenReturn(Optional.of(latestSummary));
        when(orderServiceClient.getOrderDetails("ORD-LATEST-SHIP", "token-42")).thenReturn(Optional.of(details));

        String result = tool.getMyOrderStatus("latest");

        assertThat(result).contains("Order Status for ORD-LATEST-SHIP:");
    }

    @Test
    @DisplayName("getMyOrderStatus: Refuses access when customer attempts to inspect another customer's status")
    void getMyOrderStatus_ownerMismatch_returnsInaccessibleMessage() {
        authenticateUser("42", "token-42");

        OrderDetailsDto victimOrder = new OrderDetailsDto(
                "ORD-VICTIM-99", 99L, "victim@example.com", BigDecimal.valueOf(1000.00), "USD",
                "CONFIRMED", null, LocalDateTime.now(), Collections.emptyList(), null, null, null, null);

        when(orderServiceClient.getOrderDetails("ORD-VICTIM-99", "token-42")).thenReturn(Optional.of(victimOrder));

        String result = tool.getMyOrderStatus("ORD-VICTIM-99");

        assertThat(result).isEqualTo("I couldn't find that order in your account.");
    }

    // -------------------------------------------------------------
    // 5. Preserved lookupOrder Tests
    // -------------------------------------------------------------

    @Test
    @DisplayName("lookupOrder: Should return order details when authenticated customer owns the order")
    void lookupOrder_ownerMatch_returnsOrderSummary() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("42", "n/a", Collections.emptyList()));

        OrderDetailsDto mockOrder = new OrderDetailsDto(
                "ORD-20261115-ABC123", 42L, "alice@example.com", BigDecimal.valueOf(199.99), "USD",
                "CONFIRMED", LocalDateTime.of(2026, 11, 15, 20, 0));

        when(orderServiceClient.getOrderDetails(eq("ORD-20261115-ABC123"), any())).thenReturn(Optional.of(mockOrder));

        String result = tool.lookupOrder("ORD-20261115-ABC123");

        assertThat(result).contains("Order Summary:");
        assertThat(result).contains("Order Number: ORD-20261115-ABC123");
        assertThat(result).contains("Status: CONFIRMED");
        assertThat(result).contains("Total: 199.99 USD");
        assertThat(result).contains("Customer Email: alice@example.com");
    }

    @Test
    @DisplayName("lookupOrder: Should refuse access when customer attempts to inspect another customer's order")
    void lookupOrder_ownerMismatch_refusesAccess() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("42", "n/a", Collections.emptyList()));

        OrderDetailsDto mockOrder = new OrderDetailsDto(
                "ORD-OTHER-99", 99L, "bob@example.com", BigDecimal.valueOf(500.00), "USD",
                "CONFIRMED", LocalDateTime.of(2026, 11, 15, 20, 0));

        when(orderServiceClient.getOrderDetails(eq("ORD-OTHER-99"), any())).thenReturn(Optional.of(mockOrder));

        String result = tool.lookupOrder("ORD-OTHER-99");

        assertThat(result).isEqualTo("Order not found or does not belong to you.");
    }

    @Test
    @DisplayName("lookupOrder: Should reject order lookup when unauthenticated")
    void lookupOrder_unauthenticated_rejected() {
        SecurityContextHolder.clearContext();

        String result = tool.lookupOrder("ORD-20261115-ABC123");

        assertThat(result).isEqualTo("You must be signed in to check order status.");
    }

    @Test
    @DisplayName("lookupOrder: Should return not found when Order Service returns empty")
    void lookupOrder_notFound() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("42", "n/a", Collections.emptyList()));

        when(orderServiceClient.getOrderDetails(eq("ORD-NONEXISTENT"), any())).thenReturn(Optional.empty());

        String result = tool.lookupOrder("ORD-NONEXISTENT");

        assertThat(result).isEqualTo("Order not found.");
    }

    @Test
    @DisplayName("lookupOrder: Should handle Order Service outages gracefully")
    void lookupOrder_serviceOutage_handled() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("42", "n/a", Collections.emptyList()));

        when(orderServiceClient.getOrderDetails(anyString(), any()))
                .thenThrow(new OrderServiceClientException("Order service timeout"));

        String result = tool.lookupOrder("ORD-ERROR");

        assertThat(result).isEqualTo("Order service is temporarily unavailable. Please try again later.");
    }

    @Test
    @DisplayName("lookupOrder: Should validate blank order number")
    void lookupOrder_blankNumber() {
        String result = tool.lookupOrder("   ");
        assertThat(result).isEqualTo("Please provide a valid order number.");
    }
}
