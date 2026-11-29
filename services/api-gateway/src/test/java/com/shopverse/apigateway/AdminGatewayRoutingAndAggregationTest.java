package com.shopverse.apigateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AdminGatewayRoutingAndAggregationTest {

    private static HttpServer discoveryServer;
    private static HttpServer userServer;
    private static HttpServer productServer;
    private static HttpServer notificationServer;
    private static HttpServer cartServer;
    private static HttpServer orderServer;
    private static HttpServer paymentServer;
    private static HttpServer aiServer;

    private static final AtomicReference<String> capturedUserAuthHeader = new AtomicReference<>();
    private static final AtomicReference<String> capturedUserRolesHeader = new AtomicReference<>();
    private static final AtomicReference<String> capturedCorrelationHeader = new AtomicReference<>();
    private static volatile boolean simulatePaymentAuditError = false;
    private static volatile String notificationHealthMode = "UNKNOWN";

    @Autowired
    private ApplicationContext context;

    @Autowired
    private RouteLocator routeLocator;

    private WebTestClient webTestClient;

    @BeforeAll
    static void startMockDownstreamServers() throws IOException {
        userServer = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            capturedUserAuthHeader.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            capturedUserRolesHeader.set(exchange.getRequestHeaders().getFirst("X-User-Roles"));
            capturedCorrelationHeader.set(exchange.getRequestHeaders().getFirst("X-Correlation-ID"));

            if ("/actuator/health".equals(path)) {
                writeJson(exchange, 200, "{\"status\":\"UP\",\"components\":{\"db\":{\"details\":{\"url\":\"jdbc:sqlserver://secret-host\"}}}}");
                return;
            }
            if (path.endsWith("/audit-logs")) {
                writeJson(exchange, 200, """
                        {
                          "content": [
                            {
                              "id": 10,
                              "actorUserId": 1,
                              "actorEmail": "admin@shopverse.com",
                              "actionType": "USER_STATUS_CHANGED",
                              "resourceType": "USER",
                              "resourceId": "42",
                              "beforeState": "ACTIVE",
                              "afterState": "SUSPENDED",
                              "reason": "Fraud review",
                              "correlationId": "corr-u",
                              "createdAt": "2026-11-11T10:15:00"
                            }
                          ]
                        }
                        """);
                return;
            }
            writeJson(exchange, 200, "{\"content\":[],\"totalElements\":0}");
        });

        productServer = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/actuator/health".equals(path)) {
                writeJson(exchange, 200, "{\"status\":\"UP\"}");
                return;
            }
            if (path.endsWith("/audit-logs")) {
                writeJson(exchange, 200, """
                        {
                          "content": [
                            {
                              "id": 20,
                              "actorUserId": 1,
                              "actorEmail": "admin@shopverse.com",
                              "actionType": "STOCK_ADJUSTED",
                              "resourceType": "PRODUCT",
                              "resourceId": "501",
                              "beforeState": "10",
                              "afterState": "25",
                              "reason": "Restock",
                              "correlationId": "corr-p",
                              "createdAt": "2026-11-11T12:00:00"
                            }
                          ]
                        }
                        """);
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        cartServer = startServer(exchange -> {
            if ("/actuator/health".equals(exchange.getRequestURI().getPath())) {
                // Intentionally slow to test bounded timeout fallback
                try {
                    Thread.sleep(900);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                writeJson(exchange, 200, "{\"status\":\"UP\"}");
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        orderServer = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/actuator/health".equals(path)) {
                writeJson(exchange, 503, "{\"status\":\"DOWN\"}");
                return;
            }
            if (path.endsWith("/audit-logs")) {
                writeJson(exchange, 200, """
                        {
                          "content": [
                            {
                              "id": 30,
                              "actorUserId": 1,
                              "actorEmail": "admin@shopverse.com",
                              "actionType": "SHIPMENT_CREATED",
                              "resourceType": "SHIPMENT",
                              "resourceId": "SHP-100",
                              "beforeState": null,
                              "afterState": "READY_FOR_PICKUP",
                              "reason": "Dispatched",
                              "correlationId": "corr-s",
                              "createdAt": "2026-11-11T11:30:00"
                            }
                          ]
                        }
                        """);
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        discoveryServer = startServer(exchange -> {
            if ("/actuator/health".equals(exchange.getRequestURI().getPath())) {
                writeJson(exchange, 200, "{\"status\":\"UP\"}");
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        notificationServer = startServer(exchange -> {
            if ("/actuator/health".equals(exchange.getRequestURI().getPath())) {
                switch (notificationHealthMode) {
                    case "UP" -> writeJson(exchange, 200, "{\"status\":\"UP\",\"components\":{\"mail\":{\"status\":\"UP\",\"details\":{\"password\":\"smtp-secret\"}}}}");
                    case "DOWN_503" -> writeJson(exchange, 503, "{\"status\":\"DOWN\",\"components\":{\"db\":{\"details\":{\"url\":\"jdbc:sqlserver://secret-notif-host\"}}}}");
                    case "DROP" -> exchange.close();
                    default -> writeJson(exchange, 200, "{\"status\":\"UNKNOWN\"}");
                }
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        paymentServer = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/actuator/health".equals(path)) {
                writeJson(exchange, 200, "{\"status\":\"UP\"}");
                return;
            }
            if (path.endsWith("/audit-logs")) {
                if (simulatePaymentAuditError) {
                    writeJson(exchange, 500, "{\"detail\":\"Simulated outage\"}");
                } else {
                    writeJson(exchange, 200, "{\"content\":[]}");
                }
                return;
            }
            writeJson(exchange, 404, "{}");
        });

        aiServer = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/actuator/health".equals(path)) {
                writeJson(exchange, 200, "{\"status\":\"UP\"}");
                return;
            }
            writeJson(exchange, 404, "{}");
        });
    }

    @AfterAll
    static void stopMockDownstreamServers() {
        stopQuietly(discoveryServer);
        stopQuietly(userServer);
        stopQuietly(productServer);
        stopQuietly(notificationServer);
        stopQuietly(cartServer);
        stopQuietly(orderServer);
        stopQuietly(paymentServer);
        stopQuietly(aiServer);
    }

    @DynamicPropertySource
    static void registerDownstreamUrls(DynamicPropertyRegistry registry) {
        registry.add("app.services.discovery-server.url", () -> "http://localhost:" + discoveryServer.getAddress().getPort());
        registry.add("app.services.user-service.url", () -> "http://localhost:" + userServer.getAddress().getPort());
        registry.add("app.services.product-service.url", () -> "http://localhost:" + productServer.getAddress().getPort());
        registry.add("app.services.notification-service.url", () -> "http://localhost:" + notificationServer.getAddress().getPort());
        registry.add("app.services.cart-service.url", () -> "http://localhost:" + cartServer.getAddress().getPort());
        registry.add("app.services.order-service.url", () -> "http://localhost:" + orderServer.getAddress().getPort());
        registry.add("app.services.payment-service.url", () -> "http://localhost:" + paymentServer.getAddress().getPort());
        registry.add("app.services.ai-service.url", () -> "http://localhost:" + aiServer.getAddress().getPort());
        registry.add("app.admin.health-timeout-ms", () -> "350");
        registry.add("app.admin.audit-timeout-ms", () -> "1500");
    }

    @BeforeEach
    void setUp() {
        this.webTestClient = WebTestClient.bindToApplicationContext(context)
                .configureClient()
                .baseUrl("http://localhost:8080")
                .build();
        capturedUserAuthHeader.set(null);
        capturedUserRolesHeader.set(null);
        capturedCorrelationHeader.set(null);
        simulatePaymentAuditError = false;
        notificationHealthMode = "UNKNOWN";
    }

    @Test
    @DisplayName("1. All admin and shipment routes are registered in RouteLocator")
    void allAdminAndShipmentRoutesRegistered() {
        List<String> routeIds = routeLocator.getRoutes().map(Route::getId).collectList().block();
        assertThat(routeIds).contains(
                "order-service-shipments",
                "admin-user-service",
                "admin-product-service",
                "admin-order-service",
                "admin-shipment-service",
                "admin-payment-service"
        );
    }

    @Test
    @DisplayName("2. Edge blocks external /api/v1/internal/** and /api/v1/orders/*/payment-callback with 403 Forbidden")
    void externalInternalAndCallbackRoutesBlockedAtEdge() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");

        webTestClient.get()
                .uri("/api/v1/internal/users/42")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden();

        webTestClient.post()
                .uri("/api/v1/orders/ORD-100/payment-callback")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("3. Edge rejects unauthenticated (401), USER (403), and SERVICE (403) callers on Gateway-local and proxied /api/v1/admin/** endpoints")
    void adminEndpointsRejectUnauthUserAndServiceTokens() {
        String userToken = TestJwtUtil.generateValidToken(42L, "customer@shopverse.com", "USER");
        String serviceToken = TestJwtUtil.generateValidToken(0L, "internal@shopverse.com", "SERVICE");

        // Unauthenticated -> 401
        webTestClient.get().uri("/api/v1/admin/health")
                .exchange().expectStatus().isUnauthorized();
        webTestClient.get().uri("/api/v1/admin/audit-logs")
                .exchange().expectStatus().isUnauthorized();
        webTestClient.get().uri("/api/v1/admin/users")
                .exchange().expectStatus().isUnauthorized();

        // Spoofed X-User-Roles header without token -> 401
        webTestClient.get().uri("/api/v1/admin/health")
                .header("X-User-Roles", "ROLE_ADMIN")
                .exchange().expectStatus().isUnauthorized();

        // Customer USER -> 403
        webTestClient.get().uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .exchange().expectStatus().isForbidden();
        webTestClient.get().uri("/api/v1/admin/audit-logs")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .exchange().expectStatus().isForbidden();
        webTestClient.get().uri("/api/v1/admin/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .exchange().expectStatus().isForbidden();

        // Internal SERVICE -> 403
        webTestClient.get().uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                .exchange().expectStatus().isForbidden();
        webTestClient.get().uri("/api/v1/admin/audit-logs")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                .exchange().expectStatus().isForbidden();
        webTestClient.get().uri("/api/v1/admin/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("4. Proxied admin route strips spoofed headers, forwards verified headers, and propagates Authorization + X-Correlation-ID")
    void proxiedAdminRouteForwardsVerifiedHeaders() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");

        webTestClient.get()
                .uri("/api/v1/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .header("X-User-Roles", "ROLE_FAKE_SUPER_ADMIN")
                .header("X-Correlation-ID", "corr-admin-proxy-1")
                .exchange()
                .expectStatus().isOk();

        assertThat(capturedUserAuthHeader.get()).isEqualTo("Bearer " + adminToken);
        assertThat(capturedUserRolesHeader.get()).doesNotContain("ROLE_FAKE_SUPER_ADMIN");
        assertThat(capturedUserRolesHeader.get()).contains("ROLE_ADMIN");
        assertThat(capturedCorrelationHeader.get()).isEqualTo("corr-admin-proxy-1");
    }

    @Test
    @DisplayName("5. GET /api/v1/admin/health probes services cleanly, handles timeouts/503, and sanitizes actuator details")
    void platformHealthAggregatesAndSanitizes() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");

        webTestClient.get()
                .uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.overallStatus").isEqualTo("DEGRADED")
                .jsonPath("$.totalServices").isEqualTo(9)
                .jsonPath("$.upCount").isEqualTo(6)
                .jsonPath("$.downCount").isEqualTo(3)
                .jsonPath("$.services[0].service").isEqualTo("api-gateway")
                .jsonPath("$.services[0].status").isEqualTo("UP")
                .jsonPath("$.services[1].service").isEqualTo("discovery-server")
                .jsonPath("$.services[1].status").isEqualTo("UP")
                .jsonPath("$.services[2].service").isEqualTo("user-service")
                .jsonPath("$.services[2].status").isEqualTo("UP")
                .jsonPath("$.services[3].service").isEqualTo("product-service")
                .jsonPath("$.services[3].status").isEqualTo("UP")
                .jsonPath("$.services[4].service").isEqualTo("notification-service")
                .jsonPath("$.services[4].status").isEqualTo("UNKNOWN")
                .jsonPath("$.services[5].service").isEqualTo("cart-service")
                .jsonPath("$.services[5].status").isEqualTo("DOWN")
                .jsonPath("$.services[6].service").isEqualTo("order-service")
                .jsonPath("$.services[6].status").isEqualTo("DOWN")
                .jsonPath("$.services[7].service").isEqualTo("payment-service")
                .jsonPath("$.services[7].status").isEqualTo("UP")
                .jsonPath("$.services[8].service").isEqualTo("ai-service")
                .jsonPath("$.services[8].status").isEqualTo("UP")
                .consumeWith(res -> {
                    String body = new String(res.getResponseBody(), StandardCharsets.UTF_8);
                    assertThat(body).doesNotContain("jdbc:sqlserver://secret-host");
                });
    }

    @Test
    @DisplayName("5b. GET /api/v1/admin/health includes notification-service consistently when UP, 503 DOWN, or unreachable")
    void platformHealthIncludesNotificationServiceInUpAndDownStates() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");

        notificationHealthMode = "UP";
        webTestClient.get()
                .uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.overallStatus").isEqualTo("DEGRADED")
                // Updated totalServices to 9 and upCount to 7 to include ai-service (UP)
                // .jsonPath("$.totalServices").isEqualTo(8)
                // .jsonPath("$.upCount").isEqualTo(6)
                .jsonPath("$.totalServices").isEqualTo(9)
                .jsonPath("$.upCount").isEqualTo(7)
                .jsonPath("$.downCount").isEqualTo(2)
                .jsonPath("$.services[4].service").isEqualTo("notification-service")
                .jsonPath("$.services[4].status").isEqualTo("UP")
                .consumeWith(res -> {
                    String body = new String(res.getResponseBody(), StandardCharsets.UTF_8);
                    assertThat(body).doesNotContain("smtp-secret");
                });

        notificationHealthMode = "DOWN_503";
        webTestClient.get()
                .uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.overallStatus").isEqualTo("DEGRADED")
                // Updated totalServices to 9 and upCount to 6 to include ai-service (UP)
                // .jsonPath("$.totalServices").isEqualTo(8)
                // .jsonPath("$.upCount").isEqualTo(5)
                .jsonPath("$.totalServices").isEqualTo(9)
                .jsonPath("$.upCount").isEqualTo(6)
                .jsonPath("$.downCount").isEqualTo(3)
                .jsonPath("$.services[4].service").isEqualTo("notification-service")
                .jsonPath("$.services[4].status").isEqualTo("DOWN")
                .consumeWith(res -> {
                    String body = new String(res.getResponseBody(), StandardCharsets.UTF_8);
                    assertThat(body).doesNotContain("secret-notif-host");
                });

        notificationHealthMode = "DROP";
        webTestClient.get()
                .uri("/api/v1/admin/health")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.overallStatus").isEqualTo("DEGRADED")
                // Updated totalServices to 9 and upCount to 6 to include ai-service (UP)
                // .jsonPath("$.totalServices").isEqualTo(8)
                // .jsonPath("$.upCount").isEqualTo(5)
                .jsonPath("$.totalServices").isEqualTo(9)
                .jsonPath("$.upCount").isEqualTo(6)
                .jsonPath("$.downCount").isEqualTo(3)
                .jsonPath("$.services[4].service").isEqualTo("notification-service")
                .jsonPath("$.services[4].status").isEqualTo("DOWN");
    }

    @Test
    @DisplayName("6. GET /api/v1/admin/audit-logs merges sorted logs across services and surfaces partialFailures without failing")
    void auditLogsAggregatesConcurrentlyAndHandlesPartialFailure() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");
        simulatePaymentAuditError = true;

        webTestClient.get()
                .uri("/api/v1/admin/audit-logs?page=0&size=10")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                .header("X-Correlation-ID", "corr-audit-agg-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.content.length()").isEqualTo(3)
                .jsonPath("$.content[0].domain").isEqualTo("PRODUCT")
                .jsonPath("$.content[1].domain").isEqualTo("SHIPMENT")
                .jsonPath("$.content[2].domain").isEqualTo("USER")
                .jsonPath("$.partialFailures.length()").isEqualTo(1)
                .jsonPath("$.partialFailures[0].domain").isEqualTo("PAYMENT");

        assertThat(capturedUserAuthHeader.get()).isEqualTo("Bearer " + adminToken);
        assertThat(capturedCorrelationHeader.get()).isEqualTo("corr-audit-agg-1");
    }

    private static HttpServer startServer(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", handler);
        server.start();
        return server;
    }

    private static void writeJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void stopQuietly(HttpServer server) {
        if (server != null) {
            server.stop(0);
        }
    }
}
