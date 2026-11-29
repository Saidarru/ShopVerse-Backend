package com.shopverse.paymentservice.config;

import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;

/**
 * Interceptor for RestTemplate that propagates the correlation ID and W3C trace context
 * downstream on outbound HTTP calls while preserving existing headers.
 */
@Component
public class CorrelationIdInterceptor implements ClientHttpRequestInterceptor {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String TRACEPARENT_HEADER = "traceparent";

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID);
        if (correlationId != null && request.getHeaders().getFirst(CORRELATION_ID_HEADER) == null) {
            request.getHeaders().add(CORRELATION_ID_HEADER, correlationId);
        }

        String traceId = MDC.get(CorrelationIdFilter.MDC_TRACE_ID);
        if (traceId != null && request.getHeaders().getFirst(TRACEPARENT_HEADER) == null) {
            String childSpanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            request.getHeaders().add(TRACEPARENT_HEADER, "00-" + traceId + "-" + childSpanId + "-01");
        }

        return execution.execute(request, body);
    }
}

