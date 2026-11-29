package com.shopverse.apigateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Ensures every incoming HTTP request is assigned a unique correlation ID
 * and W3C trace context for distributed traceability across microservices.
 * Implemented as a WebFilter so it covers all endpoints, including Actuator and Gateway routes.
 */
@Component
public class CorrelationIdGlobalFilter implements WebFilter, Ordered {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String CORRELATION_ID_ATTR = "ShopVerseCorrelationId";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String correlationId = request.getHeaders().getFirst(CORRELATION_ID_HEADER);

        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        } else {
            correlationId = correlationId.trim();
        }

        String incomingTraceparent = request.getHeaders().getFirst(TRACEPARENT_HEADER);
        String traceId;
        String spanId;
        if (incomingTraceparent != null && incomingTraceparent.startsWith("00-") && incomingTraceparent.length() >= 55) {
            String[] parts = incomingTraceparent.split("-");
            traceId = parts[1];
            spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        } else {
            traceId = UUID.randomUUID().toString().replace("-", "");
            spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        String outgoingTraceparent = "00-" + traceId + "-" + spanId + "-01";

        // Store in exchange attributes for downstream filters and logging
        exchange.getAttributes().put(CORRELATION_ID_ATTR, correlationId);

        // Ensure response also includes the correlation and trace headers
        exchange.getResponse().getHeaders().set(CORRELATION_ID_HEADER, correlationId);
        exchange.getResponse().getHeaders().set(TRACEPARENT_HEADER, outgoingTraceparent);

        // Mutate request headers to propagate downstream
        ServerHttpRequest mutatedRequest = request.mutate()
                .header(CORRELATION_ID_HEADER, correlationId)
                .header(TRACEPARENT_HEADER, outgoingTraceparent)
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    @Override
    public int getOrder() {
        // Must execute before all other filters so correlation ID is available for logging & security
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
