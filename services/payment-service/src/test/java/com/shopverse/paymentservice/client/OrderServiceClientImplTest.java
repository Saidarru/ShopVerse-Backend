package com.shopverse.paymentservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.dto.InternalOrderDto;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentAuthenticationException;
import com.shopverse.paymentservice.exception.PaymentNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OrderServiceClientImplTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer mockServer;
    private OrderServiceClientImpl client;
    private ObjectMapper objectMapper;

    private static final String ORDER_SERVICE_URL = "http://localhost:8084";
    private static final String INTERNAL_KEY = "test-internal-secret-key-123";

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        mockServer = MockRestServiceServer.createServer(restTemplate);
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
        client = new OrderServiceClientImpl(restTemplate, ORDER_SERVICE_URL, INTERNAL_KEY, objectMapper);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private Jwt createMockJwt(String subject) {
        return new Jwt(
                "mock-token-xyz-123",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", subject, "userId", Long.valueOf(subject), "role", "CUSTOMER")
        );
    }

    @Test
    @DisplayName("Should send X-Internal-Service-Key and Authorization Bearer when JWT is provided explicitly")
    void shouldSendBothInternalKeyAndCustomerJwtWhenProvided() throws Exception {
        String orderNumber = "ORD-20261116-001";
        InternalOrderDto expectedDto = new InternalOrderDto(
                orderNumber,
                42L,
                "alice@example.com",
                new BigDecimal("199.99"),
                "USD",
                "PENDING_PAYMENT",
                LocalDateTime.now().plusMinutes(15)
        );

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer my-explicit-jwt-token"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(expectedDto), MediaType.APPLICATION_JSON));

        InternalOrderDto result = client.getOrderDetails(orderNumber, "my-explicit-jwt-token");

        assertThat(result).isNotNull();
        assertThat(result.orderNumber()).isEqualTo(orderNumber);
        assertThat(result.userId()).isEqualTo(42L);
        assertThat(result.totalAmount()).isEqualByComparingTo(new BigDecimal("199.99"));
        assertThat(result.currency()).isEqualTo("USD");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should resolve customer JWT from SecurityContextHolder when not explicitly passed")
    void shouldResolveCustomerJwtFromSecurityContextHolderWhenNull() throws Exception {
        String orderNumber = "ORD-20261116-002";
        Jwt jwt = createMockJwt("55");
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt, Collections.emptyList());
        SecurityContextHolder.getContext().setAuthentication(auth);

        InternalOrderDto expectedDto = new InternalOrderDto(
                orderNumber,
                55L,
                "bob@example.com",
                new BigDecimal("49.99"),
                "USD",
                "PENDING_PAYMENT",
                LocalDateTime.now().plusMinutes(15)
        );

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer mock-token-xyz-123"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(expectedDto), MediaType.APPLICATION_JSON));

        InternalOrderDto result = client.getOrderDetails(orderNumber);

        assertThat(result).isNotNull();
        assertThat(result.orderNumber()).isEqualTo(orderNumber);
        assertThat(result.userId()).isEqualTo(55L);
        mockServer.verify();
    }

    @Test
    @DisplayName("Should resolve customer JWT from RequestContextHolder Authorization header when SecurityContext is empty")
    void shouldResolveCustomerJwtFromRequestContextHolderWhenNotInSecurityContext() throws Exception {
        String orderNumber = "ORD-20261116-003";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer request-context-jwt-token");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        InternalOrderDto expectedDto = new InternalOrderDto(
                orderNumber,
                77L,
                "charlie@example.com",
                new BigDecimal("89.00"),
                "USD",
                "PENDING_PAYMENT",
                LocalDateTime.now().plusMinutes(15)
        );

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", INTERNAL_KEY))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer request-context-jwt-token"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(expectedDto), MediaType.APPLICATION_JSON));

        InternalOrderDto result = client.getOrderDetails(orderNumber);

        assertThat(result).isNotNull();
        assertThat(result.userId()).isEqualTo(77L);
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw PaymentNotFoundException when Order Service returns 404 Not Found")
    void shouldThrowPaymentNotFoundExceptionWhenOrderServiceReturns404() {
        String orderNumber = "ORD-NONEXISTENT";

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.getOrderDetails(orderNumber, "test-jwt"))
                .isInstanceOf(PaymentNotFoundException.class)
                .hasMessageContaining("Order ORD-NONEXISTENT not found");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw PaymentAuthenticationException when Order Service returns 401 Unauthorized")
    void shouldThrowPaymentAuthenticationExceptionWhenOrderServiceReturns401() {
        String orderNumber = "ORD-20261116-004";
        String problemJson = """
                {
                    "type": "https://api.shopverse.com/errors/unauthorized",
                    "title": "Unauthorized",
                    "status": 401,
                    "detail": "Invalid or expired customer authentication token"
                }
                """;

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(problemJson));

        assertThatThrownBy(() -> client.getOrderDetails(orderNumber, "expired-jwt"))
                .isInstanceOf(PaymentAuthenticationException.class)
                .hasMessageContaining("Invalid or expired customer authentication token");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw PaymentAccessDeniedException with detail when Order Service returns 403 Forbidden")
    void shouldThrowPaymentAccessDeniedExceptionWhenOrderServiceReturns403() {
        String orderNumber = "ORD-20261116-005";
        String problemJson = """
                {
                    "type": "https://api.shopverse.com/errors/forbidden",
                    "title": "Forbidden",
                    "status": 403,
                    "detail": "Customer does not own this order"
                }
                """;

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(problemJson));

        assertThatThrownBy(() -> client.getOrderDetails(orderNumber, "intruder-jwt"))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("Customer does not own this order");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw PaymentAccessDeniedException when Order Service rejects due to missing customer token")
    void shouldThrowPaymentAccessDeniedExceptionWhenTokenMissingOnOrderService() {
        String orderNumber = "ORD-20261116-006";
        String problemJson = """
                {
                    "type": "https://api.shopverse.com/errors/forbidden",
                    "title": "Forbidden",
                    "status": 403,
                    "detail": "Missing customer authentication token"
                }
                """;

        mockServer.expect(requestTo(ORDER_SERVICE_URL + "/api/v1/internal/orders/" + orderNumber))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(problemJson));

        assertThatThrownBy(() -> client.getOrderDetails(orderNumber, null))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("Missing customer authentication token");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when orderNumber is null or blank")
    void shouldThrowIllegalArgumentExceptionWhenOrderNumberBlank() {
        assertThatThrownBy(() -> client.getOrderDetails(null, "jwt"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> client.getOrderDetails("   ", "jwt"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
