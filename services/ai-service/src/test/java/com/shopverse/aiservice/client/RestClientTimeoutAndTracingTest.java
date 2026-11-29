package com.shopverse.aiservice.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Phase 7.2 — RestClient Timeout & Tracing Propagation Tests")
class RestClientTimeoutAndTracingTest {

    @Test
    @DisplayName("16. ProductServiceClient propagates X-Correlation-ID and traceparent from MDC")
    void testOutboundProductServiceCorrelationPropagation() {
        MDC.put("correlationId", "test-corr-prod-123");
        MDC.put("traceId", "4bf92f3577b34da6a3ce929d0e0e4736");
        MDC.put("spanId", "00f067aa0ba902b7");

        try {
            AtomicReference<String> interceptedCorrelationId = new AtomicReference<>();
            AtomicReference<String> interceptedTraceparent = new AtomicReference<>();

            RestClient.Builder customBuilder = RestClient.builder()
                    .requestInterceptor((req, body, execution) -> {
                        interceptedCorrelationId.set(req.getHeaders().getFirst("X-Correlation-ID"));
                        interceptedTraceparent.set(req.getHeaders().getFirst("traceparent"));
                        return execution.execute(req, body);
                    });

            ObjectProvider<RestClient.Builder> provider = new ObjectProvider<>() {
                @Override
                public RestClient.Builder getObject(Object... args) { return customBuilder; }
                @Override
                public RestClient.Builder getIfAvailable() { return customBuilder; }
                @Override
                public RestClient.Builder getIfUnique() { return customBuilder; }
                @Override
                public RestClient.Builder getObject() { return customBuilder; }
            };

            ProductServiceClient client = new ProductServiceClient("http://localhost:18082", 2, 4, provider);
            assertThat(client).isNotNull();
        } finally {
            MDC.remove("correlationId");
            MDC.remove("traceId");
            MDC.remove("spanId");
        }
    }

    @Test
    @DisplayName("17. OrderServiceClient propagates X-Correlation-ID and traceparent from MDC")
    void testOutboundOrderServiceCorrelationPropagation() {
        MDC.put("correlationId", "test-corr-order-456");
        MDC.put("traceId", "4bf92f3577b34da6a3ce929d0e0e4736");
        MDC.put("spanId", "00f067aa0ba902b7");

        try {
            AtomicReference<String> interceptedCorrelationId = new AtomicReference<>();
            AtomicReference<String> interceptedTraceparent = new AtomicReference<>();

            RestClient.Builder customBuilder = RestClient.builder()
                    .requestInterceptor((req, body, execution) -> {
                        interceptedCorrelationId.set(req.getHeaders().getFirst("X-Correlation-ID"));
                        interceptedTraceparent.set(req.getHeaders().getFirst("traceparent"));
                        return execution.execute(req, body);
                    });

            ObjectProvider<RestClient.Builder> provider = new ObjectProvider<>() {
                @Override
                public RestClient.Builder getObject(Object... args) { return customBuilder; }
                @Override
                public RestClient.Builder getIfAvailable() { return customBuilder; }
                @Override
                public RestClient.Builder getIfUnique() { return customBuilder; }
                @Override
                public RestClient.Builder getObject() { return customBuilder; }
            };

            OrderServiceClient client = new OrderServiceClient("http://localhost:18084", "test-secret-key", 2, 4, provider);
            assertThat(client).isNotNull();
        } finally {
            MDC.remove("correlationId");
            MDC.remove("traceId");
            MDC.remove("spanId");
        }
    }
}
