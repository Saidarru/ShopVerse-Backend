package com.shopverse.apigateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Defense-in-depth WebFilter protecting Gateway-local /api/v1/admin/** endpoints
 * (e.g., /api/v1/admin/health and /api/v1/admin/audit-logs) and failing closed
 * unless JwtValidationGlobalFilter has verified a valid RS256 ADMIN token.
 */
@Component
public class AdminGatewaySecurityWebFilter implements WebFilter, Ordered {

    private final ObjectMapper objectMapper;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public AdminGatewaySecurityWebFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getRawPath();
        HttpMethod method = exchange.getRequest().getMethod();

        if (HttpMethod.OPTIONS.equals(method)
                || (!pathMatcher.match("/api/v1/admin", path) && !pathMatcher.match("/api/v1/admin/**", path))) {
            return chain.filter(exchange);
        }

        if (!Boolean.TRUE.equals(exchange.getAttribute(JwtValidationGlobalFilter.JWT_VALIDATED_ATTR))) {
            return writeError(exchange, HttpStatus.UNAUTHORIZED, "Unauthorized",
                    "Authentication required for admin endpoint");
        }

        if (!Boolean.TRUE.equals(exchange.getAttribute(JwtValidationGlobalFilter.VERIFIED_ADMIN_ATTR))) {
            return writeError(exchange, HttpStatus.FORBIDDEN, "Forbidden",
                    "Administrator role required for admin endpoint");
        }

        return chain.filter(exchange);
    }

    private Mono<Void> writeError(ServerWebExchange exchange, HttpStatus status, String title, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);

        String correlationId = exchange.getAttributeOrDefault(
                CorrelationIdGlobalFilter.CORRELATION_ID_ATTR,
                "unknown"
        );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", title);
        body.put("status", status.value());
        body.put("detail", detail);
        body.put("instance", exchange.getRequest().getURI().getRawPath());
        body.put("timestamp", Instant.now().toString());
        body.put("correlationId", correlationId);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException ex) {
            bytes = ("{\"status\":" + status.value() + ",\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 25;
    }
}
