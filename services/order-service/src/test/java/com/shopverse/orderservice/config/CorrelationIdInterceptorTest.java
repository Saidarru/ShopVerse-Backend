package com.shopverse.orderservice.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CorrelationIdInterceptorTest {

    private CorrelationIdInterceptor interceptor;

    @Mock
    private HttpRequest request;

    @Mock
    private ClientHttpRequestExecution execution;

    @Mock
    private ClientHttpResponse response;

    private HttpHeaders headers;

    @BeforeEach
    void setUp() {
        interceptor = new CorrelationIdInterceptor();
        headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("intercept: injects correlation ID and traceparent from MDC into outgoing HTTP headers")
    void testInjectsCorrelationAndTraceHeaders() throws IOException {
        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "corr-order-98765");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");

        when(execution.execute(request, new byte[0])).thenReturn(response);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo("corr-order-98765");
        assertThat(headers.getFirst(CorrelationIdFilter.TRACEPARENT_HEADER))
                .startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-")
                .endsWith("-01");

        verify(execution).execute(request, new byte[0]);
    }

    @Test
    @DisplayName("intercept: preserves existing authorization and idempotency headers without modification")
    void testPreservesExistingHeaders() throws IOException {
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer test-jwt-token");
        headers.add("Idempotency-Key", "idemp-key-abc-123");
        headers.add(CorrelationIdFilter.CORRELATION_ID_HEADER, "preexisting-corr-id");

        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "mdc-corr-id-should-not-override");

        when(execution.execute(request, new byte[0])).thenReturn(response);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer test-jwt-token");
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo("idemp-key-abc-123");
        assertThat(headers.getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo("preexisting-corr-id");
    }
}

