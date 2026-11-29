package com.shopverse.apigateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.apigateway.ratelimit.InMemoryTokenBucketRateLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gateway Global Filter enforcing rate limits on ShopVerse AI endpoints.
 *
 * Requirements:
 * - Applied strictly to AI endpoints (/api/v1/ai/**).
 * - Distinct rate limits for customer chat, customer MCP, and admin AI.
 * - Keyed by verified user identity extracted by JwtValidationGlobalFilter, completely preventing header spoofing.
 * - Returns HTTP 429 with RFC 7807 Problem JSON and Retry-After header when limit is exceeded.
 * - Low-cardinality Micrometer metrics tracking.
 * - Never rate limits or blocks standard catalogue, cart, order, or payment APIs.
 */
@Component
public class AiRateLimitingGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AiRateLimitingGlobalFilter.class);
    private static final String METRIC_RATE_LIMIT_EXCEEDED = "shopverse.gateway.rate_limit.exceeded";

    private final InMemoryTokenBucketRateLimiter rateLimiter;
    private final MeterRegistry meterRegistry;
    private final ObjectMapper objectMapper;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public AiRateLimitingGlobalFilter(
            InMemoryTokenBucketRateLimiter rateLimiter,
            MeterRegistry meterRegistry,
            ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.meterRegistry = meterRegistry;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getRawPath();

        // 1. Pass through immediately for all non-AI routes (catalogue, cart, orders, payments, auth)
        if (!isAiRoute(path)) {
            return chain.filter(exchange);
        }

        // 2. Determine route category
        InMemoryTokenBucketRateLimiter.RouteType routeType = resolveRouteType(path);

        // 3. Extract verified user identity (cryptographically verified by JwtValidationGlobalFilter)
        String verifiedUserId = exchange.getAttribute(JwtValidationGlobalFilter.VERIFIED_USER_ID_ATTR);
        if (verifiedUserId == null || verifiedUserId.isBlank()) {
            // If request is unauthenticated, use client remote address or fallback
            verifiedUserId = exchange.getRequest().getRemoteAddress() != null
                    ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                    : "anonymous";
        }

        // 4. Evaluate in-memory token bucket rate limit
        InMemoryTokenBucketRateLimiter.ConsumptionResult result = rateLimiter.tryConsume(verifiedUserId, routeType);

        if (!result.allowed()) {
            log.warn("Rate limit exceeded on [{}] for user [{}]. Category: [{}]. Retry-After: {}s",
                    path, verifiedUserId, routeType, result.retryAfterSeconds());

            // Increment low-cardinality metric
            meterRegistry.counter(METRIC_RATE_LIMIT_EXCEEDED,
                    "route_type", routeType.name().toLowerCase()
            ).increment();

            return rateLimitedResponse(exchange, result.retryAfterSeconds(), routeType);
        }

        // Append remaining tokens header for clients
        exchange.getResponse().getHeaders().add("X-RateLimit-Remaining", String.valueOf(result.remainingTokens()));
        return chain.filter(exchange);
    }

    private boolean isAiRoute(String path) {
        return path != null && (path.startsWith("/api/v1/ai") || pathMatcher.match("/api/v1/ai/**", path));
    }

    private InMemoryTokenBucketRateLimiter.RouteType resolveRouteType(String path) {
        if (pathMatcher.match("/api/v1/ai/admin/**", path) || pathMatcher.match("/api/v1/ai/mcp/admin/**", path)) {
            return InMemoryTokenBucketRateLimiter.RouteType.ADMIN_AI;
        }
        if (pathMatcher.match("/api/v1/ai/mcp/customer/**", path)) {
            return InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_MCP;
        }
        return InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_CHAT;
    }

    private Mono<Void> rateLimitedResponse(
            ServerWebExchange exchange,
            long retryAfterSeconds,
            InMemoryTokenBucketRateLimiter.RouteType routeType) {

        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));

        String correlationId = exchange.getAttributeOrDefault(
                CorrelationIdGlobalFilter.CORRELATION_ID_ATTR,
                "unknown"
        );

        Map<String, Object> errorBody = new LinkedHashMap<>();
        errorBody.put("type", "about:blank");
        errorBody.put("title", "Too Many Requests");
        errorBody.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        errorBody.put("detail", "AI request rate limit exceeded for category [" + routeType.name() + "]. Please retry after " + retryAfterSeconds + " seconds.");
        errorBody.put("instance", exchange.getRequest().getURI().getRawPath());
        errorBody.put("timestamp", Instant.now().toString());
        errorBody.put("correlationId", correlationId);
        errorBody.put("retryAfterSeconds", retryAfterSeconds);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(errorBody);
        } catch (JsonProcessingException e) {
            bytes = ("{\"status\":429,\"title\":\"Too Many Requests\"}").getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        // Runs immediately after JwtValidationGlobalFilter (Ordered.HIGHEST_PRECEDENCE + 20)
        return Ordered.HIGHEST_PRECEDENCE + 30;
    }
}
