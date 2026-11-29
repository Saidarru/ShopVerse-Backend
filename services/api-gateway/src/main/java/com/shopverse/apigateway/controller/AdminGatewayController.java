package com.shopverse.apigateway.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.apigateway.dto.AdminAggregatedAuditLogItem;
import com.shopverse.apigateway.dto.AdminAggregatedAuditLogResponse;
import com.shopverse.apigateway.dto.AdminAuditPartialFailureDto;
import com.shopverse.apigateway.dto.AdminHealthSummaryResponse;
import com.shopverse.apigateway.dto.AdminServiceHealthDto;
import com.shopverse.apigateway.filter.CorrelationIdGlobalFilter;
import com.shopverse.apigateway.filter.JwtValidationGlobalFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Gateway-hosted administrative aggregation endpoints:
 * - GET /api/v1/admin/health: probes service /actuator/health endpoints with sanitization and timeout bounds
 * - GET /api/v1/admin/audit-logs: concurrently aggregates domain audit logs with partial-failure resilience
 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminGatewayController {

    private static final Logger log = LoggerFactory.getLogger(AdminGatewayController.class);
    private static final Set<String> ALLOWED_DOMAINS = Set.of("USER", "PRODUCT", "ORDER", "SHIPMENT", "PAYMENT");

    private final WebClient directWebClient;
    private final WebClient loadBalancedWebClient;
    private final ObjectMapper objectMapper;
    private final String discoveryServerUrl;
    private final String userServiceUrl;
    private final String productServiceUrl;
    private final String notificationServiceUrl;
    private final String cartServiceUrl;
    private final String orderServiceUrl;
    private final String paymentServiceUrl;
    private final String aiServiceUrl;
    private final long healthTimeoutMs;
    private final long auditTimeoutMs;

    @Autowired
    public AdminGatewayController(
            @Autowired(required = false) WebClient.Builder webClientBuilder,
            @Autowired(required = false) ReactorLoadBalancerExchangeFilterFunction lbFilter,
            ObjectMapper objectMapper,
            @Value("${DISCOVERY_SERVER_URL:${app.services.discovery-server.url:http://localhost:8761}}") String discoveryServerUrl,
            @Value("${USER_SERVICE_URL:${app.services.user-service.url:http://localhost:8081}}") String userServiceUrl,
            @Value("${PRODUCT_SERVICE_URL:${app.services.product-service.url:http://localhost:8082}}") String productServiceUrl,
            @Value("${NOTIFICATION_SERVICE_URL:${app.services.notification-service.url:http://localhost:8083}}") String notificationServiceUrl,
            @Value("${CART_SERVICE_URL:${app.services.cart-service.url:http://localhost:8085}}") String cartServiceUrl,
            @Value("${ORDER_SERVICE_URL:${app.services.order-service.url:http://localhost:8084}}") String orderServiceUrl,
            @Value("${PAYMENT_SERVICE_URL:${app.services.payment-service.url:http://localhost:8086}}") String paymentServiceUrl,
            @Value("${AI_SERVICE_URL:${app.services.ai-service.url:http://localhost:8087}}") String aiServiceUrl,
            @Value("${app.admin.health-timeout-ms:1800}") long healthTimeoutMs,
            @Value("${app.admin.audit-timeout-ms:2500}") long auditTimeoutMs) {
        WebClient.Builder effectiveBuilder = webClientBuilder != null ? webClientBuilder : WebClient.builder();
        this.directWebClient = effectiveBuilder.build();
        this.loadBalancedWebClient = lbFilter != null
                ? effectiveBuilder.clone().filter(lbFilter).build()
                : this.directWebClient;
        this.objectMapper = objectMapper;
        this.discoveryServerUrl = discoveryServerUrl;
        this.userServiceUrl = userServiceUrl;
        this.productServiceUrl = productServiceUrl;
        this.notificationServiceUrl = notificationServiceUrl;
        this.cartServiceUrl = cartServiceUrl;
        this.orderServiceUrl = orderServiceUrl;
        this.paymentServiceUrl = paymentServiceUrl;
        this.aiServiceUrl = aiServiceUrl;
        this.healthTimeoutMs = healthTimeoutMs;
        this.auditTimeoutMs = auditTimeoutMs;
    }

    @GetMapping("/health")
    public Mono<ResponseEntity<AdminHealthSummaryResponse>> getPlatformHealth(ServerWebExchange exchange) {
        assertVerifiedAdmin(exchange);
        String correlationId = resolveCorrelationId(exchange);

        List<ServiceTarget> targets = List.of(
                new ServiceTarget("discovery-server", discoveryServerUrl),
                new ServiceTarget("user-service", userServiceUrl),
                new ServiceTarget("product-service", productServiceUrl),
                new ServiceTarget("notification-service", notificationServiceUrl),
                new ServiceTarget("cart-service", cartServiceUrl),
                new ServiceTarget("order-service", orderServiceUrl),
                new ServiceTarget("payment-service", paymentServiceUrl),
                new ServiceTarget("ai-service", aiServiceUrl)
        );

        AdminServiceHealthDto gatewaySelf = new AdminServiceHealthDto(
                "api-gateway",
                "UP",
                0L,
                Instant.now(),
                "API Gateway operational"
        );

        return Flux.fromIterable(targets)
                .flatMapSequential(target -> probeServiceHealth(target, correlationId))
                .collectList()
                .map(downstreamResults -> {
                    List<AdminServiceHealthDto> allServices = new ArrayList<>();
                    allServices.add(gatewaySelf);
                    allServices.addAll(downstreamResults);

                    int upCount = (int) allServices.stream().filter(s -> "UP".equals(s.status())).count();
                    int downCount = allServices.size() - upCount;
                    String overallStatus = downCount == 0 ? "UP" : "DEGRADED";

                    return ResponseEntity.ok(new AdminHealthSummaryResponse(
                            overallStatus,
                            Instant.now(),
                            allServices.size(),
                            upCount,
                            downCount,
                            allServices
                    ));
                });
    }

    @GetMapping("/audit-logs")
    public Mono<ResponseEntity<AdminAggregatedAuditLogResponse>> getAggregatedAuditLogs(
            ServerWebExchange exchange,
            @RequestParam(required = false) String domain,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        assertVerifiedAdmin(exchange);

        if (page < 0) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page index must not be negative"));
        }
        if (size < 1 || size > 100) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size must be between 1 and 100"));
        }

        String normalizedDomain = null;
        if (domain != null && !domain.isBlank()) {
            normalizedDomain = domain.trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_DOMAINS.contains(normalizedDomain)) {
                return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported audit log domain: " + domain));
            }
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String correlationId = resolveCorrelationId(exchange);

        List<AuditSourceTarget> targets = buildAuditTargets(normalizedDomain);
        int fetchSize = Math.min(Math.max((page + 1) * size, 20), 100);
        String requestedDomainFilter = normalizedDomain;

        return Flux.fromIterable(targets)
                .flatMap(target -> fetchAuditLogsFromService(target, actionType, actorEmail, q, from, to, fetchSize, authHeader, correlationId))
                .collectList()
                .map(results -> {
                    List<AdminAggregatedAuditLogItem> mergedItems = new ArrayList<>();
                    List<AdminAuditPartialFailureDto> failures = new ArrayList<>();

                    for (AuditFetchResult r : results) {
                        if (r.failure() != null) {
                            failures.add(r.failure());
                        }
                        for (AdminAggregatedAuditLogItem item : r.items()) {
                            if (requestedDomainFilter == null || requestedDomainFilter.equalsIgnoreCase(item.domain())) {
                                mergedItems.add(item);
                            }
                        }
                    }

                    mergedItems.sort(
                            Comparator.comparing((AdminAggregatedAuditLogItem item) -> parseTimestampForSort(item.createdAt()))
                                    .reversed()
                                    .thenComparing(AdminAggregatedAuditLogItem::id, Comparator.nullsLast(Comparator.reverseOrder()))
                    );

                    long totalElements = mergedItems.size();
                    int fromIdx = page * size;
                    List<AdminAggregatedAuditLogItem> pageContent = fromIdx >= mergedItems.size()
                            ? List.of()
                            : mergedItems.subList(fromIdx, Math.min(fromIdx + size, mergedItems.size()));
                    int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
                    boolean first = page == 0;
                    boolean last = totalPages == 0 || page >= totalPages - 1;

                    return ResponseEntity.ok(new AdminAggregatedAuditLogResponse(
                            pageContent,
                            page,
                            size,
                            totalElements,
                            totalPages,
                            first,
                            last,
                            failures
                    ));
                });
    }

    private Mono<AdminServiceHealthDto> probeServiceHealth(ServiceTarget target, String correlationId) {
        long startNanos = System.nanoTime();
        String url = target.baseUrl() + "/actuator/health";

        return clientFor(target.baseUrl())
                .get()
                .uri(url)
                .header(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, correlationId)
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .map(body -> {
                            long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                            String rawStatus = extractSanitizedHealthStatus(body);
                            if (response.statusCode().is2xxSuccessful() && "UP".equals(rawStatus)) {
                                return new AdminServiceHealthDto(target.serviceName(), "UP", latencyMs, Instant.now(), "Healthy");
                            }
                            String normalized;
                            if ("DOWN".equals(rawStatus)) {
                                normalized = "DOWN";
                            } else if ("UNKNOWN".equals(rawStatus)) {
                                normalized = "UNKNOWN";
                            } else if ("OUT_OF_SERVICE".equals(rawStatus)) {
                                normalized = "DEGRADED";
                            } else {
                                normalized = response.statusCode().is5xxServerError() ? "DOWN" : "DEGRADED";
                            }
                            return new AdminServiceHealthDto(
                                    target.serviceName(),
                                    normalized,
                                    latencyMs,
                                    Instant.now(),
                                    "HTTP " + response.statusCode().value() + " (" + rawStatus + ")"
                            );
                        }))
                .timeout(Duration.ofMillis(healthTimeoutMs))
                .onErrorResume(ex -> {
                    long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                    String detail = ex instanceof java.util.concurrent.TimeoutException
                            ? "Health probe timed out"
                            : "Service unreachable";
                    log.debug("Health probe failed for {}: {}", target.serviceName(), ex.getMessage());
                    return Mono.just(new AdminServiceHealthDto(
                            target.serviceName(),
                            "DOWN",
                            latencyMs,
                            Instant.now(),
                            detail
                    ));
                });
    }

    private String extractSanitizedHealthStatus(String body) {
        if (body == null || body.isBlank()) {
            return "UNKNOWN";
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode statusNode = root.get("status");
            if (statusNode != null && statusNode.isTextual()) {
                return switch (statusNode.asText().trim().toUpperCase(Locale.ROOT)) {
                    case "UP" -> "UP";
                    case "DOWN" -> "DOWN";
                    case "OUT_OF_SERVICE" -> "OUT_OF_SERVICE";
                    default -> "UNKNOWN";
                };
            }
        } catch (Exception ignored) {
        }
        return "UNKNOWN";
    }

    private Mono<AuditFetchResult> fetchAuditLogsFromService(
            AuditSourceTarget target,
            String actionType,
            String actorEmail,
            String q,
            String from,
            String to,
            int fetchSize,
            String authHeader,
            String correlationId) {

        UriComponentsBuilder uriBuilder = UriComponentsBuilder
                .fromUriString(target.baseUrl() + target.path())
                .queryParam("page", 0)
                .queryParam("size", fetchSize);
        if (actionType != null && !actionType.isBlank()) {
            uriBuilder.queryParam("actionType", actionType.trim());
        }
        if (actorEmail != null && !actorEmail.isBlank()) {
            uriBuilder.queryParam("actorEmail", actorEmail.trim());
        }
        if (q != null && !q.isBlank()) {
            uriBuilder.queryParam("q", q.trim());
        }
        if (from != null && !from.isBlank()) {
            uriBuilder.queryParam("from", from.trim());
        }
        if (to != null && !to.isBlank()) {
            uriBuilder.queryParam("to", to.trim());
        }

        WebClient.RequestHeadersSpec<?> req = clientFor(target.baseUrl())
                .get()
                .uri(uriBuilder.build().encode().toUriString())
                .header(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, correlationId);
        if (authHeader != null && !authHeader.isBlank()) {
            req = req.header(HttpHeaders.AUTHORIZATION, authHeader);
        }

        return req.retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofMillis(auditTimeoutMs))
                .map(json -> parseAuditItems(target, json))
                .onErrorResume(ex -> {
                    String errorMsg;
                    if (ex instanceof WebClientResponseException wcre) {
                        errorMsg = "HTTP " + wcre.getStatusCode().value();
                    } else if (ex instanceof java.util.concurrent.TimeoutException) {
                        errorMsg = "Timed out";
                    } else {
                        errorMsg = "Service unavailable";
                    }
                    log.warn("Failed fetching audit logs from {} ({}): {}", target.serviceName(), target.domain(), errorMsg);
                    return Mono.just(new AuditFetchResult(
                            List.of(),
                            new AdminAuditPartialFailureDto(target.domain(), target.serviceName(), errorMsg)
                    ));
                });
    }

    private AuditFetchResult parseAuditItems(AuditSourceTarget target, String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode contentNode = root.get("content");
            if (contentNode == null || !contentNode.isArray()) {
                return new AuditFetchResult(List.of(), null);
            }
            List<AdminAggregatedAuditLogItem> items = new ArrayList<>();
            for (JsonNode node : contentNode) {
                String resourceType = textOrNull(node, "resourceType");
                String itemDomain = "ORDER".equals(target.domain()) && "SHIPMENT".equalsIgnoreCase(resourceType)
                        ? "SHIPMENT"
                        : target.domain();

                items.add(new AdminAggregatedAuditLogItem(
                        itemDomain,
                        node.hasNonNull("id") ? node.get("id").asLong() : null,
                        node.hasNonNull("actorUserId") ? node.get("actorUserId").asLong() : null,
                        textOrNull(node, "actorEmail"),
                        textOrNull(node, "actionType"),
                        resourceType,
                        textOrNull(node, "resourceId"),
                        textOrNull(node, "beforeState"),
                        textOrNull(node, "afterState"),
                        textOrNull(node, "reason"),
                        textOrNull(node, "correlationId"),
                        textOrNull(node, "createdAt")
                ));
            }
            return new AuditFetchResult(items, null);
        } catch (Exception ex) {
            log.warn("Invalid audit log payload from {}: {}", target.serviceName(), ex.getMessage());
            return new AuditFetchResult(
                    List.of(),
                    new AdminAuditPartialFailureDto(target.domain(), target.serviceName(), "Invalid response format")
            );
        }
    }

    private List<AuditSourceTarget> buildAuditTargets(String normalizedDomain) {
        List<AuditSourceTarget> all = List.of(
                new AuditSourceTarget("USER", "user-service", userServiceUrl, "/api/v1/admin/users/audit-logs"),
                new AuditSourceTarget("PRODUCT", "product-service", productServiceUrl, "/api/v1/admin/products/audit-logs"),
                new AuditSourceTarget("ORDER", "order-service", orderServiceUrl, "/api/v1/admin/orders/audit-logs"),
                new AuditSourceTarget("PAYMENT", "payment-service", paymentServiceUrl, "/api/v1/admin/payments/audit-logs")
        );
        if (normalizedDomain == null) {
            return all;
        }
        String upstreamDomain = "SHIPMENT".equals(normalizedDomain) ? "ORDER" : normalizedDomain;
        return all.stream().filter(t -> t.domain().equals(upstreamDomain)).toList();
    }

    private WebClient clientFor(String baseUrl) {
        return (baseUrl != null && baseUrl.startsWith("lb://")) ? loadBalancedWebClient : directWebClient;
    }

    private void assertVerifiedAdmin(ServerWebExchange exchange) {
        if (!Boolean.TRUE.equals(exchange.getAttribute(JwtValidationGlobalFilter.JWT_VALIDATED_ATTR))
                || !Boolean.TRUE.equals(exchange.getAttribute(JwtValidationGlobalFilter.VERIFIED_ADMIN_ATTR))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role required");
        }
    }

    private String resolveCorrelationId(ServerWebExchange exchange) {
        String cid = exchange.getAttribute(CorrelationIdGlobalFilter.CORRELATION_ID_ATTR);
        if (cid == null || cid.isBlank()) {
            cid = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER);
        }
        return (cid != null && !cid.isBlank()) ? cid : "gateway-admin";
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return (child != null && !child.isNull()) ? child.asText() : null;
    }

    private static Instant parseTimestampForSort(String raw) {
        if (raw == null || raw.isBlank()) {
            return Instant.EPOCH;
        }
        try {
            return Instant.parse(raw);
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC);
        } catch (Exception ignored) {
            return Instant.EPOCH;
        }
    }

    private record ServiceTarget(String serviceName, String baseUrl) {}

    private record AuditSourceTarget(String domain, String serviceName, String baseUrl, String path) {}

    private record AuditFetchResult(List<AdminAggregatedAuditLogItem> items, AdminAuditPartialFailureDto failure) {}
}
