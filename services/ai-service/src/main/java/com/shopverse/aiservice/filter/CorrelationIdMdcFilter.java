package com.shopverse.aiservice.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Filter that establishes distributed tracing correlation by extracting or generating an
 * X-Correlation-ID, validating against malicious or oversized values, parsing W3C traceparent
 * headers, storing context in SLF4J MDC, propagating it into HTTP response headers,
 * and deterministically clearing it in a finally block to eliminate ThreadLocal leaks.
 */
@Component
public class CorrelationIdMdcFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(CorrelationIdMdcFilter.class);

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String MDC_CORRELATION_ID = "correlationId";
    public static final String MDC_TRACE_ID = "traceId";
    public static final String MDC_SPAN_ID = "spanId";

    private static final int MAX_CORRELATION_ID_LENGTH = 64;
    private static final Pattern VALID_CORRELATION_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,64}$");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String incomingCorrelationId = request.getHeader(CORRELATION_ID_HEADER);
        String correlationId;

        if (incomingCorrelationId == null || incomingCorrelationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        } else {
            String trimmed = incomingCorrelationId.trim();
            if (trimmed.length() > MAX_CORRELATION_ID_LENGTH || !VALID_CORRELATION_ID_PATTERN.matcher(trimmed).matches()) {
                log.warn("Sanitized invalid or oversized incoming X-Correlation-ID (length={})", trimmed.length());
                correlationId = UUID.randomUUID().toString();
            } else {
                correlationId = trimmed;
            }
        }

        MDC.put(MDC_CORRELATION_ID, correlationId);
        response.setHeader(CORRELATION_ID_HEADER, correlationId);

        // Inspect and parse optional W3C traceparent (format: 00-{traceId}-{spanId}-{flags})
        String incomingTraceparent = request.getHeader(TRACEPARENT_HEADER);
        boolean hasTraceContext = false;
        if (incomingTraceparent != null && incomingTraceparent.startsWith("00-") && incomingTraceparent.length() >= 55) {
            String[] parts = incomingTraceparent.split("-");
            if (parts.length >= 4 && parts[1].length() == 32 && parts[2].length() == 16) {
                MDC.put(MDC_TRACE_ID, parts[1]);
                MDC.put(MDC_SPAN_ID, parts[2]);
                response.setHeader(TRACEPARENT_HEADER, incomingTraceparent);
                hasTraceContext = true;
            }
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_CORRELATION_ID);
            if (hasTraceContext) {
                MDC.remove(MDC_TRACE_ID);
                MDC.remove(MDC_SPAN_ID);
            }
        }
    }
}
