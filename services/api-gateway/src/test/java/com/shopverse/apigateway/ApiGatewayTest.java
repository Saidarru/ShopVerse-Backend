package com.shopverse.apigateway;

import com.shopverse.apigateway.filter.CorrelationIdGlobalFilter;
import com.shopverse.apigateway.filter.JwtValidationGlobalFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ApiGatewayTest {

    @Autowired
    private ApplicationContext context;

    private WebTestClient webTestClient;

    @Autowired
    private JwtValidationGlobalFilter jwtValidationFilter;

    @Autowired
    private RouteLocator routeLocator;

    @BeforeEach
    void setUp() {
        this.webTestClient = WebTestClient.bindToApplicationContext(context)
                .configureClient()
                .baseUrl("http://localhost:8080")
                .build();
    }

    @Test
    @DisplayName("1. Gateway application starts up and loads all beans")
    void contextLoads() {
        assertThat(jwtValidationFilter).isNotNull();
        assertThat(routeLocator).isNotNull();
    }

    @Test
    @DisplayName("2. Actuator health endpoint is public and returns UP")
    void testActuatorHealth_Returns200() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().value(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, org.assertj.core.api.Assertions::assertThat)
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    @DisplayName("3. Public Route Access: Product catalogue read allows unauthenticated requests")
    void testPublicRoute_ProductCatalogue_AllowsAccess() {
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/products", HttpMethod.GET)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/products/123", HttpMethod.GET)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/products/search", HttpMethod.GET)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/products/batch", HttpMethod.POST)).isTrue();

        // Through WebClient, filter allows it (does NOT reject with 401)
        webTestClient.get()
                .uri("/api/v1/products")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotEqualTo(HttpStatus.UNAUTHORIZED.value()));

        webTestClient.post()
                .uri("/api/v1/products/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"productIds\":[1,2]}")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotEqualTo(HttpStatus.UNAUTHORIZED.value()));
    }

    @Test
    @DisplayName("4. Public Route Access: User login and registration allow unauthenticated requests")
    void testPublicRoute_AuthAndRegistration_AllowsAccess() {
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/auth/login", HttpMethod.POST)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/auth/refresh", HttpMethod.POST)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/auth/logout", HttpMethod.POST)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/users", HttpMethod.POST)).isTrue();
        assertThat(jwtValidationFilter.isPublicRoute("/api/v1/users/register", HttpMethod.POST)).isTrue();

        webTestClient.post()
                .uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"user@shopverse.com\",\"password\":\"secret\"}")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotEqualTo(HttpStatus.UNAUTHORIZED.value()));
    }

    @Test
    @DisplayName("5. Protected Routes: Requests without Authorization header are rejected with 401 Unauthorized")
    void testProtectedRoutes_WithoutToken_Rejected() {
        // Cart
        webTestClient.get()
                .uri("/api/v1/cart")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.title").isEqualTo("Unauthorized")
                .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).contains("missing or malformed Bearer token"))
                .jsonPath("$.correlationId").isNotEmpty();

        // Orders
        webTestClient.post()
                .uri("/api/v1/orders")
                .exchange()
                .expectStatus().isUnauthorized();

        // Payments
        webTestClient.post()
                .uri("/api/v1/payments")
                .exchange()
                .expectStatus().isUnauthorized();

        // User profile
        webTestClient.get()
                .uri("/api/v1/users/me")
                .exchange()
                .expectStatus().isUnauthorized();

        // Admin product mutation
        webTestClient.post()
                .uri("/api/v1/products")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("6. Invalid JWT: Malformed or unparseable token is rejected with 401")
    void testInvalidJwt_MalformedToken_Rejected() {
        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer totally-invalid-jwt-structure")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).contains("Malformed or invalid JWT token"));
    }

    @Test
    @DisplayName("7. Invalid Signature: Token signed with untrusted secret key is rejected with 401")
    void testInvalidJwt_WrongSecret_Rejected() {
        String token = TestJwtUtil.generateTokenWithInvalidSecret(10L, "hacker@evil.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Invalid token signature");
    }

    @Test
    @DisplayName("8. Expired JWT: Token past expiration time is rejected with 401")
    void testExpiredJwt_Rejected() {
        String token = TestJwtUtil.generateExpiredToken(10L, "buyer@shopverse.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Token has expired");
    }

    @Test
    @DisplayName("9. Invalid Issuer: Token from foreign untrusted issuer is rejected with 401")
    void testInvalidIssuer_Rejected() {
        String token = TestJwtUtil.generateTokenWithInvalidIssuer(10L, "buyer@shopverse.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Invalid token issuer");
    }

    @Test
    @DisplayName("10. Valid JWT: Passes Gateway authentication filter and forwards request")
    void testValidJwt_PassesFilter() {
        String token = TestJwtUtil.generateValidToken(10L, "buyer@shopverse.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotEqualTo(HttpStatus.UNAUTHORIZED.value()));
    }

    @Test
    @DisplayName("10a. Invalid Audience: Token with unexpected audience is rejected with 401")
    void testInvalidAudience_Rejected() {
        String token = TestJwtUtil.generateTokenWithInvalidAudience(10L, "buyer@shopverse.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Invalid token audience");
    }

    @Test
    @DisplayName("10b. Algorithm Rejection: Token signed with HS256 is rejected with 401 (RS256 required)")
    void testHs256Token_Rejected() {
        String token = TestJwtUtil.generateTokenWithHs256(10L, "buyer@shopverse.com", "USER");

        webTestClient.get()
                .uri("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Invalid token algorithm: RS256 required");
    }

    @Test
    @DisplayName("10c. Downstream Claim Forwarding: Extracts verified claims and injects X-User-* headers while overriding spoofed headers")
    void testClaimForwardingAndSanitization_AuthenticatedRequest() {
        String token = TestJwtUtil.generateValidToken(42L, "verified.user@shopverse.com", "CUSTOMER");

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/cart")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(JwtValidationGlobalFilter.HEADER_USER_ID, "999-spoofed")
                .header(JwtValidationGlobalFilter.HEADER_USER_EMAIL, "spoofed@evil.com")
                .header(JwtValidationGlobalFilter.HEADER_USER_ROLES, "ROLE_ADMIN_SPOOFED")
                .build();

        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicReference<ServerHttpRequest> forwardedRequest = new AtomicReference<>();

        jwtValidationFilter.filter(exchange, (GatewayFilterChain) mutatedExchange -> {
            forwardedRequest.set(mutatedExchange.getRequest());
            return Mono.empty();
        }).block();

        assertThat(forwardedRequest.get()).isNotNull();
        // Verified claims must be injected, completely replacing spoofed values
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_ID)).isEqualTo("42");
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_EMAIL)).isEqualTo("verified.user@shopverse.com");
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_ROLES)).isEqualTo("ROLE_CUSTOMER");
        // Bearer token must still be preserved for downstream defense-in-depth
        assertThat(forwardedRequest.get().getHeaders().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer " + token);
    }

    @Test
    @DisplayName("10d. Header Sanitization: Strips client-supplied X-User-* spoofed headers on public endpoints")
    void testHeaderSanitization_PublicRoute() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/products")
                .header(JwtValidationGlobalFilter.HEADER_USER_ID, "999-spoofed")
                .header(JwtValidationGlobalFilter.HEADER_USER_EMAIL, "spoofed@evil.com")
                .header(JwtValidationGlobalFilter.HEADER_USER_ROLES, "ROLE_ADMIN_SPOOFED")
                .build();

        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicReference<ServerHttpRequest> forwardedRequest = new AtomicReference<>();

        jwtValidationFilter.filter(exchange, (GatewayFilterChain) mutatedExchange -> {
            forwardedRequest.set(mutatedExchange.getRequest());
            return Mono.empty();
        }).block();

        assertThat(forwardedRequest.get()).isNotNull();
        // All spoofed headers must be stripped on public routes
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_ID)).isNull();
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_EMAIL)).isNull();
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_ROLES)).isNull();
    }

    @Test
    @DisplayName("11. Correlation ID: Generated automatically when missing in incoming request")
    void testCorrelationId_GeneratedWhenMissing() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().value(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, corrId -> {
                    assertThat(corrId).isNotBlank();
                    assertThat(corrId).matches("^[0-9a-fA-F-]{36}$");
                });
    }

    @Test
    @DisplayName("12. Correlation ID: Preserves incoming correlation ID if already provided")
    void testCorrelationId_PreservesIncoming() {
        String customId = "trace-client-12345-abcde";

        webTestClient.get()
                .uri("/actuator/health")
                .header(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, customId)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, customId);
    }

    @Test
    @DisplayName("13. Centralized CORS: Preflight OPTIONS request returns configured CORS headers")
    void testCorsPreflight_ReturnsHeaders() {
        webTestClient.options()
                .uri("/api/v1/cart")
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:3000")
                .expectHeader().valueEquals("Access-Control-Allow-Credentials", "true")
                .expectHeader().exists("Access-Control-Allow-Methods");
    }

    @Test
    @DisplayName("14. Route Locator: Routes are defined for all services")
    void testRouteLocator_HasRoutes() {
        routeLocator.getRoutes()
                .collectList()
                .subscribe(routes -> {
                    assertThat(routes).isNotEmpty();
                    assertThat(routes).anyMatch(r -> r.getId().contains("cart"));
                    assertThat(routes).anyMatch(r -> r.getId().contains("orders"));
                    assertThat(routes).anyMatch(r -> r.getId().contains("payments"));
                    assertThat(routes).anyMatch(r -> r.getId().contains("products"));
                    assertThat(routes).anyMatch(r -> r.getId().contains("user"));
                });
    }

    @Test
    @DisplayName("15. Address Book Routes: /api/v1/users/me/addresses requires valid JWT and forwards authenticated claims cleanly")
    void testUserAddressRoutes_JwtRequiredAndClaimsForwarded() {
        webTestClient.get()
                .uri("/api/v1/users/me/addresses")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.post()
                .uri("/api/v1/users/me/addresses")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.delete()
                .uri("/api/v1/users/me/addresses/10")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get()
                .uri("/api/v1/internal/users/10/addresses/1")
                .exchange()
                .expectStatus().isUnauthorized();

        String token = TestJwtUtil.generateValidToken(55L, "address.owner@shopverse.com", "USER");
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/users/me/addresses")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(JwtValidationGlobalFilter.HEADER_USER_ID, "999-spoofed")
                .build();

        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicReference<ServerHttpRequest> forwardedRequest = new AtomicReference<>();

        jwtValidationFilter.filter(exchange, (GatewayFilterChain) mutatedExchange -> {
            forwardedRequest.set(mutatedExchange.getRequest());
            return Mono.empty();
        }).block();

        assertThat(forwardedRequest.get()).isNotNull();
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_ID)).isEqualTo("55");
        assertThat(forwardedRequest.get().getHeaders().getFirst(JwtValidationGlobalFilter.HEADER_USER_EMAIL)).isEqualTo("address.owner@shopverse.com");
    }
}

