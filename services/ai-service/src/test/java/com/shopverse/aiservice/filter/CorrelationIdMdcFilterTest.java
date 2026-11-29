package com.shopverse.aiservice.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Phase 7.2 — CorrelationId MDC Filter & Tracing Tests")
class CorrelationIdMdcFilterTest {

    @Test
    @DisplayName("12. Should generate new valid UUID correlation ID when header is missing")
    void testCorrelationIdGenerationWhenMissing() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcCaptured = new AtomicReference<>();
        FilterChain chain = (req, res) -> mdcCaptured.set(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID));

        filter.doFilter(request, response, chain);

        assertThat(mdcCaptured.get()).isNotBlank();
        assertThat(mdcCaptured.get()).hasSize(36); // Standard UUID length
        assertThat(response.getHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER)).isEqualTo(mdcCaptured.get());
    }

    @Test
    @DisplayName("13. Should preserve valid incoming X-Correlation-ID header")
    void testValidIncomingCorrelationIdPreserved() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, "valid-gateway-corr-12345");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> mdcCaptured = new AtomicReference<>();
        FilterChain chain = (req, res) -> mdcCaptured.set(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID));

        filter.doFilter(request, response, chain);

        assertThat(mdcCaptured.get()).isEqualTo("valid-gateway-corr-12345");
        assertThat(response.getHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER)).isEqualTo("valid-gateway-corr-12345");
    }

    @Test
    @DisplayName("14. Should sanitize oversized (>64 chars) or malformed correlation IDs")
    void testInvalidOrOversizedCorrelationIdSanitized() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();

        // 1. Oversized string (>64 chars)
        String oversized = "a".repeat(100);
        MockHttpServletRequest req1 = new MockHttpServletRequest();
        req1.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, oversized);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        AtomicReference<String> mdcCaptured1 = new AtomicReference<>();
        filter.doFilter(req1, res1, (req, res) -> mdcCaptured1.set(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID)));

        assertThat(mdcCaptured1.get()).isNotEqualTo(oversized);
        assertThat(mdcCaptured1.get()).hasSize(36); // Replaced with UUID

        // 2. Malformed string containing invalid characters (e.g. CRLF injection attempt)
        String malformed = "corr\r\nInjected-Header: evil";
        MockHttpServletRequest req2 = new MockHttpServletRequest();
        req2.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, malformed);
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        AtomicReference<String> mdcCaptured2 = new AtomicReference<>();
        filter.doFilter(req2, res2, (req, res) -> mdcCaptured2.set(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID)));

        assertThat(mdcCaptured2.get()).isNotEqualTo(malformed);
        assertThat(mdcCaptured2.get()).hasSize(36);
    }

    @Test
    @DisplayName("15. Response header includes correlation ID and W3C traceparent when present")
    void testResponseCorrelationHeaderAndTraceparent() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, "corr-req-789");
        String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        request.addHeader(CorrelationIdMdcFilter.TRACEPARENT_HEADER, traceparent);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> traceIdCaptured = new AtomicReference<>();
        AtomicReference<String> spanIdCaptured = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            traceIdCaptured.set(MDC.get(CorrelationIdMdcFilter.MDC_TRACE_ID));
            spanIdCaptured.set(MDC.get(CorrelationIdMdcFilter.MDC_SPAN_ID));
        };

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER)).isEqualTo("corr-req-789");
        assertThat(response.getHeader(CorrelationIdMdcFilter.TRACEPARENT_HEADER)).isEqualTo(traceparent);
        assertThat(traceIdCaptured.get()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(spanIdCaptured.get()).isEqualTo("00f067aa0ba902b7");
    }

    @Test
    @DisplayName("18. MDC cleanup occurs after successful request processing")
    void testMdcCleanupAfterSuccessfulRequest() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, "cleanup-test-id");
        request.addHeader(CorrelationIdMdcFilter.TRACEPARENT_HEADER, "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID)).isEqualTo("cleanup-test-id");
            assertThat(MDC.get(CorrelationIdMdcFilter.MDC_TRACE_ID)).isNotNull();
        });

        // Outside filter execution, all MDC keys must be cleared
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID)).isNull();
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_SPAN_ID)).isNull();
    }

    @Test
    @DisplayName("19. MDC cleanup occurs even when filter chain throws an unhandled exception")
    void testMdcCleanupAfterException() {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, "exception-test-id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain failingChain = (req, res) -> {
            throw new RuntimeException("Simulated controller failure");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Simulated controller failure");

        // Guarantees zero ThreadLocal leaks on exceptions
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_CORRELATION_ID)).isNull();
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(CorrelationIdMdcFilter.MDC_SPAN_ID)).isNull();
    }

    @Test
    @DisplayName("20. Reused thread does not leak previous correlation context to subsequent requests")
    void testThreadReuseWithoutContextLeakage() throws ServletException, IOException {
        CorrelationIdMdcFilter filter = new CorrelationIdMdcFilter();

        // Request 1 on current thread
        MockHttpServletRequest req1 = new MockHttpServletRequest();
        req1.addHeader(CorrelationIdMdcFilter.CORRELATION_ID_HEADER, "request-1-corr");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(req1, res1, (req, res) -> assertThat(MDC.get("correlationId")).isEqualTo("request-1-corr"));

        assertThat(MDC.get("correlationId")).isNull();

        // Request 2 on same thread without incoming correlation header (simulating new client)
        MockHttpServletRequest req2 = new MockHttpServletRequest();
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        AtomicReference<String> req2Captured = new AtomicReference<>();
        filter.doFilter(req2, res2, (req, res) -> req2Captured.set(MDC.get("correlationId")));

        // Must NOT see "request-1-corr"; must be a newly generated UUID
        assertThat(req2Captured.get()).isNotEqualTo("request-1-corr");
        assertThat(req2Captured.get()).hasSize(36);
        assertThat(MDC.get("correlationId")).isNull();
    }
}
