package com.shopverse.apigateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Structured, non-sensitive access and performance logging filter.
 * Logs method, path, remote client, correlation ID, status code, and latency.
 * Strictly never logs authorization tokens, passwords, payment info, or payload bodies.
 */
@Component
public class RequestLoggingGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingGlobalFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long startTime = System.currentTimeMillis();
        ServerHttpRequest request = exchange.getRequest();
        String correlationId = exchange.getAttributeOrDefault(
                CorrelationIdGlobalFilter.CORRELATION_ID_ATTR,
                "unknown"
        );

        String method = request.getMethod() != null ? request.getMethod().name() : "UNKNOWN";
        String path = request.getURI().getRawPath();
        String remoteAddress = formatRemoteAddress(request.getRemoteAddress());

        log.info("[REQ] corrId={} method={} path={} client={}", correlationId, method, path, remoteAddress);

        return chain.filter(exchange).then(Mono.fromRunnable(() -> {
            long durationMs = System.currentTimeMillis() - startTime;
            HttpStatusCode status = exchange.getResponse().getStatusCode();
            int statusCode = status != null ? status.value() : 200;

            log.info("[RESP] corrId={} method={} path={} status={} durationMs={}",
                    correlationId, method, path, statusCode, durationMs);
        }));
    }

    private String formatRemoteAddress(InetSocketAddress address) {
        if (address == null || address.getAddress() == null) {
            return "unknown";
        }
        return address.getAddress().getHostAddress();
    }

    @Override
    public int getOrder() {
        // Runs immediately after CorrelationIdGlobalFilter
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}

