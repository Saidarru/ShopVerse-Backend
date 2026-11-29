package com.shopverse.paymentservice.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "corr-pay-98765");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");

        when(execution.execute(request, new byte[0])).thenReturn(response);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER))
                .isEqualTo("corr-pay-98765");
        String traceparent = headers.getFirst(CorrelationIdInterceptor.TRACEPARENT_HEADER);
        assertThat(traceparent).isNotNull();
        assertThat(traceparent).startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-");
        assertThat(traceparent).endsWith("-01");

        verify(execution).execute(request, new byte[0]);
    }

    @Test
    @DisplayName("intercept: preserves existing correlation ID and traceparent headers on request")
    void testPreservesExistingHeaders() throws IOException {
        headers.set(CorrelationIdInterceptor.CORRELATION_ID_HEADER, "existing-corr-id");
        headers.set(CorrelationIdInterceptor.TRACEPARENT_HEADER, "00-existingtrace-01");

        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "new-corr-id");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "new-trace-id");

        when(execution.execute(request, new byte[0])).thenReturn(response);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(CorrelationIdInterceptor.CORRELATION_ID_HEADER))
                .isEqualTo("existing-corr-id");
        assertThat(headers.getFirst(CorrelationIdInterceptor.TRACEPARENT_HEADER))
                .isEqualTo("00-existingtrace-01");
    }
}

