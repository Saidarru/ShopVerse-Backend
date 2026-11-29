package com.shopverse.aiservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.client.dto.OrderItemDto;
import com.shopverse.aiservice.client.dto.OrderSummaryDto;
import com.shopverse.aiservice.exception.OrderServiceClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OrderServiceClientTest {

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer mockServer;
    private OrderServiceClient client;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private static final String BASE_URL = "http://localhost:8084";
    private static final String INTERNAL_KEY = "test-internal-key-123";

    @BeforeEach
    void setUp() {
        restClientBuilder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();

        @SuppressWarnings("unchecked")
        ObjectProvider<RestClient.Builder> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable(org.mockito.ArgumentMatchers.any())).thenReturn(restClientBuilder);

        client = new OrderServiceClient(BASE_URL, INTERNAL_KEY, provider);
    }

    @Test
    @DisplayName("Should return order details when order exists and valid internal key is sent")
    void getOrderDetails_success() throws Exception {
        OrderDetailsDto mockDto = new OrderDetailsDto(
                "ORD-20261115-ABC123",
                42L,
                "alice@example.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 15, 20, 0)
        );

        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-20261115-ABC123"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andRespond(withSuccess(objectMapper.writeValueAsString(mockDto), MediaType.APPLICATION_JSON));

        Optional<OrderDetailsDto> result = client.getOrderDetails("ORD-20261115-ABC123");

        assertThat(result).isPresent();
        assertThat(result.get().orderNumber()).isEqualTo("ORD-20261115-ABC123");
        assertThat(result.get().userId()).isEqualTo(42L);
        assertThat(result.get().status()).isEqualTo("CONFIRMED");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return Optional.empty when order is not found (404)")
    void getOrderDetails_notFound_returnsEmpty() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-MISSING"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        Optional<OrderDetailsDto> result = client.getOrderDetails("ORD-MISSING");

        assertThat(result).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw OrderServiceClientException on 500 server error")
    void getOrderDetails_serverError_throwsException() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-FAIL"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> client.getOrderDetails("ORD-FAIL"))
                .isInstanceOf(OrderServiceClientException.class)
                .hasMessageContaining("Failed to communicate with Order Service");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw IllegalStateException if internal service key is null or blank")
    void constructor_missingInternalKey_throwsIllegalStateException() {
        @SuppressWarnings("unchecked")
        ObjectProvider<RestClient.Builder> provider = mock(ObjectProvider.class);

        assertThatThrownBy(() -> new OrderServiceClient(BASE_URL, null, provider))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Internal service key is not configured");

        assertThatThrownBy(() -> new OrderServiceClient(BASE_URL, "   ", provider))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Internal service key is not configured");
    }

    @Test
    @DisplayName("Should forward customer JWT in Authorization header when provided")
    void getOrderDetails_withCustomerJwt_forwardsAuthorizationHeader() throws Exception {
        OrderDetailsDto mockDto = new OrderDetailsDto(
                "ORD-20261115-ABC123",
                42L,
                "alice@example.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 15, 20, 0)
        );

        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-20261115-ABC123"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header("Authorization", "Bearer sample-customer-jwt-token"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(mockDto), MediaType.APPLICATION_JSON));

        Optional<OrderDetailsDto> result = client.getOrderDetails("ORD-20261115-ABC123", "sample-customer-jwt-token");

        assertThat(result).isPresent();
        assertThat(result.get().orderNumber()).isEqualTo("ORD-20261115-ABC123");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return Optional.empty when order service responds with 403 Forbidden")
    void getOrderDetails_forbidden_returnsEmpty() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-FORBIDDEN"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        Optional<OrderDetailsDto> result = client.getOrderDetails("ORD-FORBIDDEN", "sample-token");

        assertThat(result).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return empty without network call when orderNumber is null or blank")
    void getOrderDetails_blank_returnsEmpty() {
        assertThat(client.getOrderDetails(null)).isEmpty();
        assertThat(client.getOrderDetails("   ")).isEmpty();
    }

    @Test
    @DisplayName("Should retrieve enriched order details with line items and shipment tracking")
    void getOrderDetails_withItemsAndShipment_returnsEnrichedDto() throws Exception {
        OrderItemDto item1 = new OrderItemDto(101L, "Wireless Mouse", "WM-01", 1, BigDecimal.valueOf(49.99), BigDecimal.valueOf(49.99));
        OrderItemDto item2 = new OrderItemDto(102L, "USB-C Cable", "UC-02", 2, BigDecimal.valueOf(25.00), BigDecimal.valueOf(50.00));
        OrderDetailsDto enrichedDto = new OrderDetailsDto(
                "ORD-20261118-ENRICHED",
                42L,
                "customer@example.com",
                BigDecimal.valueOf(99.99),
                "INR",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 18, 14, 0),
                LocalDateTime.of(2026, 11, 18, 12, 0),
                List.of(item1, item2),
                "IN_TRANSIT",
                "BlueDart",
                "BD-123456",
                LocalDateTime.of(2026, 11, 21, 18, 0)
        );

        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/ORD-20261118-ENRICHED"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header("Authorization", "Bearer valid-jwt"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(enrichedDto), MediaType.APPLICATION_JSON));

        Optional<OrderDetailsDto> result = client.getOrderDetails("ORD-20261118-ENRICHED", "valid-jwt");

        assertThat(result).isPresent();
        OrderDetailsDto dto = result.get();
        assertThat(dto.items()).hasSize(2);
        assertThat(dto.items().get(0).productName()).isEqualTo("Wireless Mouse");
        assertThat(dto.carrier()).isEqualTo("BlueDart");
        assertThat(dto.trackingNumber()).isEqualTo("BD-123456");
        assertThat(dto.shipmentStatus()).isEqualTo("IN_TRANSIT");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should retrieve recent orders with limit query param and headers")
    void getRecentOrders_success_returnsList() throws Exception {
        OrderSummaryDto summary1 = new OrderSummaryDto(
                "ORD-001", "CONFIRMED", BigDecimal.valueOf(100.00), "INR",
                LocalDateTime.of(2026, 11, 18, 10, 0), 2, "Product A (x1), Product B (x1)");
        OrderSummaryDto summary2 = new OrderSummaryDto(
                "ORD-002", "DELIVERED", BigDecimal.valueOf(50.00), "INR",
                LocalDateTime.of(2026, 11, 15, 10, 0), 1, "Product C (x1)");

        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=3"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "3"))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header("Authorization", "Bearer valid-jwt"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(List.of(summary1, summary2)), MediaType.APPLICATION_JSON));

        List<OrderSummaryDto> result = client.getRecentOrders(3, "valid-jwt");

        assertThat(result).hasSize(2);
        assertThat(result.get(0).orderNumber()).isEqualTo("ORD-001");
        assertThat(result.get(1).orderNumber()).isEqualTo("ORD-002");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should cap recent orders limit at 5 even if larger limit requested")
    void getRecentOrders_limitCappedAtFive() throws Exception {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=5"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "5"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<OrderSummaryDto> result = client.getRecentOrders(50, "valid-jwt");

        assertThat(result).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return empty list when recent orders returns 403 or 404")
    void getRecentOrders_forbiddenOrNotFound_returnsEmptyList() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=3"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        List<OrderSummaryDto> result = client.getRecentOrders(3, "bad-jwt");

        assertThat(result).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw OrderServiceClientException when recent orders returns 500")
    void getRecentOrders_serverError_throwsException() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=3"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> client.getRecentOrders(3, "valid-jwt"))
                .isInstanceOf(OrderServiceClientException.class)
                .hasMessageContaining("Failed to communicate with Order Service");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should retrieve latest order as first element of recent orders")
    void getLatestOrder_success_returnsFirst() throws Exception {
        OrderSummaryDto summary1 = new OrderSummaryDto(
                "ORD-LATEST", "CONFIRMED", BigDecimal.valueOf(250.00), "INR",
                LocalDateTime.of(2026, 11, 18, 12, 0), 3, "Widget (x3)");

        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "1"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(List.of(summary1)), MediaType.APPLICATION_JSON));

        Optional<OrderSummaryDto> latest = client.getLatestOrder("valid-jwt");

        assertThat(latest).isPresent();
        assertThat(latest.get().orderNumber()).isEqualTo("ORD-LATEST");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return Optional.empty when customer has no orders")
    void getLatestOrder_noOrders_returnsEmpty() {
        mockServer.expect(requestTo("http://localhost:8084/api/v1/internal/orders/recent?limit=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        Optional<OrderSummaryDto> latest = client.getLatestOrder("valid-jwt");

        assertThat(latest).isEmpty();
        mockServer.verify();
    }
}
