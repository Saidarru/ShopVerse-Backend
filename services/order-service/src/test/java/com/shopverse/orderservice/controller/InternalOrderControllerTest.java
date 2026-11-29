package com.shopverse.orderservice.controller;

import com.shopverse.orderservice.dto.InternalOrderDetailsDto;
import com.shopverse.orderservice.dto.InternalOrderItemDto;
import com.shopverse.orderservice.dto.InternalOrderSummaryDto;
import com.shopverse.orderservice.exception.GlobalExceptionHandler;
import com.shopverse.orderservice.exception.OrderNotFoundException;
import com.shopverse.orderservice.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InternalOrderControllerTest {

    private MockMvc mockMvc;

    @Mock
    private OrderService orderService;

    @Mock
    private JwtDecoder jwtDecoder;

    @Mock
    private ObjectProvider<JwtDecoder> jwtDecoderProvider;

    private static final String INTERNAL_KEY = "test-internal-secret-key";

    @BeforeEach
    void setUp() {
        lenient().when(jwtDecoderProvider.getIfAvailable()).thenReturn(jwtDecoder);
        InternalOrderController controller = new InternalOrderController(orderService, INTERNAL_KEY, jwtDecoderProvider);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private Jwt createMockJwt(String subject, String role) {
        return new Jwt(
                "mock-token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", subject, "role", role, "roles", Collections.singletonList("ROLE_" + role))
        );
    }

    // =========================================================================
    // 1. Existing Endpoint: GET /api/v1/internal/orders/{orderNumber}
    // =========================================================================

    @Test
    @DisplayName("Should return 200 OK when internal key is valid and customer JWT matches order userId")
    void getInternalOrderDetails_validKeyAndMatchingCustomerJwt_returnsOk() throws Exception {
        InternalOrderDetailsDto mockDto = new InternalOrderDetailsDto(
                "ORD-20261115-ABC123",
                42L,
                "alice@example.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 15, 20, 0)
        );

        when(orderService.getInternalOrderDetails("ORD-20261115-ABC123")).thenReturn(mockDto);
        when(jwtDecoder.decode("valid-customer-token")).thenReturn(createMockJwt("42", "CUSTOMER"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer valid-customer-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261115-ABC123"))
                .andExpect(jsonPath("$.userId").value(42))
                .andExpect(jsonPath("$.totalAmount").value(149.99));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when internal key is valid but customer JWT does not match order userId")
    void getInternalOrderDetails_mismatchedCustomerJwt_returnsForbidden() throws Exception {
        InternalOrderDetailsDto mockDto = new InternalOrderDetailsDto(
                "ORD-20261115-ABC123",
                99L,
                "bob@example.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 15, 20, 0)
        );

        when(orderService.getInternalOrderDetails("ORD-20261115-ABC123")).thenReturn(mockDto);
        when(jwtDecoder.decode("customer-42-token")).thenReturn(createMockJwt("42", "CUSTOMER"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer customer-42-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Customer does not own this order"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when internal key is valid but customer JWT is missing")
    void getInternalOrderDetails_missingCustomerJwt_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Missing customer authentication token"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when internal key is valid but customer JWT is invalid or expired")
    void getInternalOrderDetails_invalidOrExpiredJwt_returnsForbidden() throws Exception {
        when(jwtDecoder.decode("expired-token")).thenThrow(new BadJwtException("Token has expired"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer expired-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Invalid or expired customer authentication token"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when internal service key is invalid")
    void getInternalOrderDetails_invalidInternalKey_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", "wrong-internal-key")
                        .header("Authorization", "Bearer some-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Invalid internal service key"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when internal service key is missing")
    void getInternalOrderDetails_missingInternalKey_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("Authorization", "Bearer some-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Missing required internal service key"));
    }

    @Test
    @DisplayName("Should return 200 OK when caller has ADMIN role regardless of order userId")
    void getInternalOrderDetails_adminRole_returnsOk() throws Exception {
        InternalOrderDetailsDto mockDto = new InternalOrderDetailsDto(
                "ORD-20261115-ABC123",
                99L,
                "bob@example.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 15, 20, 0)
        );

        when(orderService.getInternalOrderDetails("ORD-20261115-ABC123")).thenReturn(mockDto);
        when(jwtDecoder.decode("admin-token")).thenReturn(createMockJwt("1", "ADMIN"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261115-ABC123")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer admin-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261115-ABC123"))
                .andExpect(jsonPath("$.userId").value(99));
    }

    @Test
    @DisplayName("Should return 404 when order number does not exist")
    void getInternalOrderDetails_orderNotFound_returns404() throws Exception {
        when(orderService.getInternalOrderDetails("ORD-NONEXISTENT"))
                .thenThrow(new OrderNotFoundException("orderNumber ORD-NONEXISTENT"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-NONEXISTENT")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer customer-42-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Should return enriched line items and shipment details when available")
    void getInternalOrderDetails_withItemsAndShipment_returnsFullDetails() throws Exception {
        InternalOrderItemDto item = new InternalOrderItemDto(
                101L, "Sony WH-1000XM5 Headphones", "SONY-WH-XM5-BLK", 1,
                BigDecimal.valueOf(399.99), BigDecimal.valueOf(399.99)
        );
        InternalOrderDetailsDto fullDto = new InternalOrderDetailsDto(
                "ORD-20261118-XYZ999",
                42L,
                "alice@example.com",
                BigDecimal.valueOf(399.99),
                "USD",
                "SHIPPED",
                null,
                LocalDateTime.of(2026, 11, 18, 10, 0),
                List.of(item),
                "IN_TRANSIT",
                "FedEx",
                "TRK-FDX-123456",
                LocalDateTime.of(2026, 11, 20, 18, 0)
        );

        when(orderService.getInternalOrderDetails("ORD-20261118-XYZ999")).thenReturn(fullDto);
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261118-XYZ999")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261118-XYZ999"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].productName").value("Sony WH-1000XM5 Headphones"))
                .andExpect(jsonPath("$.items[0].sku").value("SONY-WH-XM5-BLK"))
                .andExpect(jsonPath("$.items[0].quantity").value(1))
                .andExpect(jsonPath("$.shipmentStatus").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.carrier").value("FedEx"))
                .andExpect(jsonPath("$.trackingNumber").value("TRK-FDX-123456"));
    }

    @Test
    @DisplayName("Should return null shipment fields honestly when order has not yet shipped")
    void getInternalOrderDetails_unshippedOrder_returnsNullShipmentFields() throws Exception {
        InternalOrderItemDto item = new InternalOrderItemDto(
                102L, "USB-C Fast Charger", "CHG-USBC-65W", 2,
                BigDecimal.valueOf(25.00), BigDecimal.valueOf(50.00)
        );
        InternalOrderDetailsDto fullDto = new InternalOrderDetailsDto(
                "ORD-20261118-UNSHIPPED",
                42L,
                "alice@example.com",
                BigDecimal.valueOf(50.00),
                "USD",
                "CONFIRMED",
                null,
                LocalDateTime.of(2026, 11, 18, 11, 0),
                List.of(item),
                null,
                null,
                null,
                null
        );

        when(orderService.getInternalOrderDetails("ORD-20261118-UNSHIPPED")).thenReturn(fullDto);
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));

        mockMvc.perform(get("/api/v1/internal/orders/ORD-20261118-UNSHIPPED")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261118-UNSHIPPED"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.shipmentStatus").doesNotExist())
                .andExpect(jsonPath("$.carrier").doesNotExist())
                .andExpect(jsonPath("$.trackingNumber").doesNotExist())
                .andExpect(jsonPath("$.estimatedDeliveryAt").doesNotExist());
    }

    // =========================================================================
    // 2. New Endpoint: GET /api/v1/internal/orders/recent
    // =========================================================================

    @Test
    @DisplayName("Should return 200 OK with recent orders list for authenticated customer (single order)")
    void getRecentOrders_singleOrder_returnsOk() throws Exception {
        InternalOrderSummaryDto summary = new InternalOrderSummaryDto(
                "ORD-20261118-001",
                "CONFIRMED",
                BigDecimal.valueOf(99.99),
                "USD",
                LocalDateTime.of(2026, 11, 18, 12, 0),
                1,
                "Mechanical Keyboard (x1)"
        );

        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 5)).thenReturn(List.of(summary));

        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].orderNumber").value("ORD-20261118-001"))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].totalAmount").value(99.99))
                .andExpect(jsonPath("$[0].itemCount").value(1))
                .andExpect(jsonPath("$[0].itemSummary").value("Mechanical Keyboard (x1)"));
    }

    @Test
    @DisplayName("Should return 200 OK with multiple recent orders, newest first")
    void getRecentOrders_multipleOrders_returnsNewestFirst() throws Exception {
        InternalOrderSummaryDto o1 = new InternalOrderSummaryDto(
                "ORD-NEWEST", "CONFIRMED", BigDecimal.valueOf(120.00), "USD",
                LocalDateTime.of(2026, 11, 18, 14, 0), 2, "Sneakers (x1), Socks (x1)"
        );
        InternalOrderSummaryDto o2 = new InternalOrderSummaryDto(
                "ORD-OLDER", "DELIVERED", BigDecimal.valueOf(45.00), "USD",
                LocalDateTime.of(2026, 11, 10, 9, 30), 1, "Water Bottle (x1)"
        );

        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 5)).thenReturn(List.of(o1, o2));

        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].orderNumber").value("ORD-NEWEST"))
                .andExpect(jsonPath("$[1].orderNumber").value("ORD-OLDER"));
    }

    @Test
    @DisplayName("Should return 200 OK with empty array when customer has zero orders")
    void getRecentOrders_noOrders_returnsEmptyList() throws Exception {
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 5)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("Should enforce default limit 5 when limit parameter is omitted")
    void getRecentOrders_defaultLimit_enforces5() throws Exception {
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 5)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(orderService).getRecentOrdersForCustomer(42L, 5);
    }

    @Test
    @DisplayName("Should cap maximum limit to 10 when client requests larger limit")
    void getRecentOrders_maxLimitEnforcement_capsAt10() throws Exception {
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 10)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/internal/orders/recent?limit=50")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(orderService).getRecentOrdersForCustomer(42L, 10);
    }

    @Test
    @DisplayName("Should enforce minimum limit 1 when client requests zero or negative limit")
    void getRecentOrders_negativeLimit_sanitizesTo1() throws Exception {
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 1)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/internal/orders/recent?limit=-5")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(orderService).getRecentOrdersForCustomer(42L, 1);
    }

    @Test
    @DisplayName("Should return 403 Forbidden on recent orders when internal service key is missing")
    void getRecentOrders_missingInternalKey_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("Authorization", "Bearer some-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Missing required internal service key"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden on recent orders when internal service key is invalid")
    void getRecentOrders_invalidInternalKey_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", "bad-key")
                        .header("Authorization", "Bearer some-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Invalid internal service key"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden on recent orders when customer JWT is missing")
    void getRecentOrders_missingCustomerJwt_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Missing customer authentication token"));
    }

    @Test
    @DisplayName("Should return 403 Forbidden on recent orders when customer JWT is invalid or expired")
    void getRecentOrders_invalidOrExpiredJwt_returnsForbidden() throws Exception {
        when(jwtDecoder.decode("expired-token")).thenThrow(new BadJwtException("Token has expired"));

        mockMvc.perform(get("/api/v1/internal/orders/recent")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer expired-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Invalid or expired customer authentication token"));
    }

    @Test
    @DisplayName("Should derive customer identity strictly from JWT sub and ignore spoofed query parameters")
    void getRecentOrders_spoofedQueryParam_ignoredAndDerivesFromJwt() throws Exception {
        when(jwtDecoder.decode("token-42")).thenReturn(createMockJwt("42", "CUSTOMER"));
        when(orderService.getRecentOrdersForCustomer(42L, 5)).thenReturn(Collections.emptyList());

        // Attacker attempts to pass userId=99 and customerId=99 as query params
        mockMvc.perform(get("/api/v1/internal/orders/recent?userId=99&customerId=99")
                        .header("X-Internal-Service-Key", INTERNAL_KEY)
                        .header("Authorization", "Bearer token-42")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // Verifies strictly that user 42 was queried, NEVER user 99
        verify(orderService).getRecentOrdersForCustomer(42L, 5);
    }
}
