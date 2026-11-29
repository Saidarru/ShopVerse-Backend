package com.shopverse.userservice.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CorrelationIdFilterTest {

    private CorrelationIdFilter filter;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        filter = new CorrelationIdFilter();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("doFilterInternal: preserves existing correlation ID and binds to MDC during chain execution")
    void testPreservesExistingCorrelationId() throws ServletException, IOException {
        String existingCorrId = "client-provided-corr-12345";
        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn(existingCorrId);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/users");
        when(response.getStatus()).thenReturn(200);

        AtomicReference<String> mdcCorrIdDuringExecution = new AtomicReference<>();
        doAnswer(invocation -> {
            mdcCorrIdDuringExecution.set(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID));
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(mdcCorrIdDuringExecution.get()).isEqualTo(existingCorrId);
        verify(response).setHeader(CorrelationIdFilter.CORRELATION_ID_HEADER, existingCorrId);
        // Verify MDC cleared after completion
        assertThat(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID)).isNull();
        assertThat(MDC.get(CorrelationIdFilter.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(CorrelationIdFilter.MDC_SPAN_ID)).isNull();
    }

    @Test
    @DisplayName("doFilterInternal: generates new UUID correlation ID when header is missing")
    void testGeneratesCorrelationIdWhenMissing() throws ServletException, IOException {
        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn(null);
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/v1/auth/login");
        when(response.getStatus()).thenReturn(200);

        AtomicReference<String> mdcCorrIdDuringExecution = new AtomicReference<>();
        doAnswer(invocation -> {
            mdcCorrIdDuringExecution.set(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID));
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(mdcCorrIdDuringExecution.get()).isNotBlank();
        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(response).setHeader(eq(CorrelationIdFilter.CORRELATION_ID_HEADER), headerCaptor.capture());
        assertThat(headerCaptor.getValue()).isEqualTo(mdcCorrIdDuringExecution.get());

        // Verify MDC is cleared after completion
        assertThat(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID)).isNull();
    }

    @Test
    @DisplayName("doFilterInternal: propagates existing W3C traceparent and creates child span")
    void testPropagatesTraceparentContext() throws ServletException, IOException {
        String existingCorrId = "corr-existing-789";
        String existingTrace = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn(existingCorrId);
        when(request.getHeader(CorrelationIdFilter.TRACEPARENT_HEADER)).thenReturn(existingTrace);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/users/me");
        when(response.getStatus()).thenReturn(200);

        AtomicReference<String> traceIdDuringExecution = new AtomicReference<>();
        AtomicReference<String> spanIdDuringExecution = new AtomicReference<>();
        doAnswer(invocation -> {
            traceIdDuringExecution.set(MDC.get(CorrelationIdFilter.MDC_TRACE_ID));
            spanIdDuringExecution.set(MDC.get(CorrelationIdFilter.MDC_SPAN_ID));
            return null;
        }).when(filterChain).doFilter(request, response);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(traceIdDuringExecution.get()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(spanIdDuringExecution.get()).isNotBlank().hasSize(16);

        ArgumentCaptor<String> traceHeaderCaptor = ArgumentCaptor.forClass(String.class);
        verify(response).setHeader(eq(CorrelationIdFilter.TRACEPARENT_HEADER), traceHeaderCaptor.capture());
        assertThat(traceHeaderCaptor.getValue()).isEqualTo("00-4bf92f3577b34da6a3ce929d0e0e4736-" + spanIdDuringExecution.get() + "-01");
    }

    @Test
    @DisplayName("doFilterInternal: cleanly clears MDC in finally block even if chain throws exception")
    void testClearsMdcOnException() throws ServletException, IOException {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/error");
        when(response.getStatus()).thenReturn(500);
        doThrow(new RuntimeException("Simulated filter chain failure")).when(filterChain).doFilter(request, response);

        assertThatThrownBy(() -> filter.doFilterInternal(request, response, filterChain))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Simulated filter chain failure");

        assertThat(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID)).isNull();
        assertThat(MDC.get(CorrelationIdFilter.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(CorrelationIdFilter.MDC_SPAN_ID)).isNull();
    }
}
