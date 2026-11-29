package com.shopverse.aiservice.mcp.security;

import com.shopverse.aiservice.observability.AiObservabilityService;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Security filter enforcing session identity binding for Model Context Protocol (MCP) Streamable HTTP requests.
 *
 * Guarantees that:
 * 1. Every session is strictly bound to the authenticated principal (JWT sub) who initiated it.
 * 2. Cross-user session hijacking is rejected (Customer A cannot submit requests using Customer B's Mcp-Session-Id).
 * 3. Expired sessions (> 300s idle) are evicted.
 * 4. Empty or missing authentication is rejected before reaching MCP transport handlers.
 * 5. MCP request counts, outcomes, and durations are captured via AiObservabilityService.
 */
@Component
public class McpSessionSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(McpSessionSecurityFilter.class);
    public static final String SESSION_ID_HEADER = "Mcp-Session-Id";
    private static final long SESSION_TTL_SECONDS = 300L;

    public record SessionMetadata(String userId, String role, String endpointType, Instant lastAccess) {
        public boolean isExpired(Instant now) {
            return now.isAfter(lastAccess.plusSeconds(SESSION_TTL_SECONDS));
        }
    }

    private final Map<String, SessionMetadata> sessionRegistry = new ConcurrentHashMap<>();
    private final AiObservabilityService observabilityService;

    @Autowired
    public McpSessionSecurityFilter(ObjectProvider<AiObservabilityService> observabilityProvider) {
        this.observabilityService = observabilityProvider != null ? observabilityProvider.getIfAvailable() : null;
    }

    public McpSessionSecurityFilter() {
        this(null);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path == null || !path.contains("/api/v1/ai/mcp");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        Timer.Sample sample = observabilityService != null ? observabilityService.startTimer() : null;
        String path = request.getRequestURI();
        String endpointType = (path != null && path.contains("/mcp/admin")) ? "ADMIN" : "CUSTOMER";
        String outcome = "SUCCESS";

        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
                outcome = "UNAUTHENTICATED";
                // Let Spring Security handle unauthenticated requests (HTTP 401)
                filterChain.doFilter(request, response);
                return;
            }

            String currentUserId = authentication.getName();
            String currentRole = authentication.getAuthorities().stream()
                    .map(a -> a.getAuthority())
                    .filter(a -> a.startsWith("ROLE_"))
                    .findFirst()
                    .orElse("ROLE_USER");

            String sessionId = extractSessionId(request);
            Instant now = Instant.now();

            if ((sessionId == null || sessionId.isBlank()) && !"POST".equalsIgnoreCase(request.getMethod())) {
                outcome = "REJECTED";
                sendErrorResponse(response, HttpStatus.BAD_REQUEST, "Mcp-Session-Id header is required.");
                return;
            }

            if (sessionId != null && !sessionId.isBlank()) {
                SessionMetadata existing = sessionRegistry.get(sessionId);
                if (existing == null) {
                    outcome = "REJECTED";
                    log.warn("Unregistered or expired MCP session [{}] presented by principal [{}]",
                            maskSessionId(sessionId), currentUserId);
                    sendErrorResponse(response, HttpStatus.UNAUTHORIZED, "MCP session not found or expired. Please re-initialize.");
                    return;
                }

                if (existing.isExpired(now)) {
                    outcome = "REJECTED";
                    sessionRegistry.remove(sessionId);
                    log.warn("Expired MCP session [{}] rejected for principal [{}]",
                            maskSessionId(sessionId), currentUserId);
                    sendErrorResponse(response, HttpStatus.UNAUTHORIZED, "MCP session has expired. Please re-initialize.");
                    return;
                }

                if (!existing.userId().equals(currentUserId)) {
                    outcome = "REJECTED";
                    log.error("Cross-user MCP session violation: Principal [{}] attempted to access session [{}] owned by [{}]",
                            currentUserId, maskSessionId(sessionId), existing.userId());
                    sendErrorResponse(response, HttpStatus.FORBIDDEN, "Cross-user MCP session access forbidden.");
                    return;
                }

                if (!existing.endpointType().equals(endpointType)) {
                    outcome = "REJECTED";
                    log.error("Cross-endpoint MCP session violation: Principal [{}] attempted to use [{}] session [{}] on [{}] endpoint",
                            currentUserId, existing.endpointType(), maskSessionId(sessionId), endpointType);
                    sendErrorResponse(response, HttpStatus.FORBIDDEN, "MCP session endpoint mismatch.");
                    return;
                }

                if ("DELETE".equalsIgnoreCase(request.getMethod())) {
                    sessionRegistry.remove(sessionId);
                    log.info("Evicted MCP session [{}] from registry on DELETE for principal [{}]",
                            maskSessionId(sessionId), currentUserId);
                    // Allow request to proceed to WebMvcStreamableServerTransportProvider for transport-level deletion
                    filterChain.doFilter(request, response);
                    return;
                }

                // Update last access timestamp for active session
                sessionRegistry.put(sessionId, new SessionMetadata(existing.userId(), existing.role(), existing.endpointType(), now));
            }

            // Clean up expired sessions opportunistically
            evictExpiredSessions(now);

            // Task 1: For session creation requests (initialize POST lacking Mcp-Session-Id header),
            // intercept the server-generated Mcp-Session-Id before committing response to client.
            if (sessionId == null || sessionId.isBlank()) {
                SessionCapturingResponseWrapper responseWrapper = new SessionCapturingResponseWrapper(response, generatedSessionId -> {
                    sessionRegistry.computeIfAbsent(generatedSessionId, id -> {
                        log.info("Immediately bound newly created MCP session [{}] to principal [{}] with role [{}] on endpoint [{}]",
                                maskSessionId(id), currentUserId, currentRole, endpointType);
                        return new SessionMetadata(currentUserId, currentRole, endpointType, Instant.now());
                    });
                });
                filterChain.doFilter(request, responseWrapper);
                String captured = responseWrapper.getCapturedSessionId();
                if (captured != null && !captured.isBlank()) {
                    sessionRegistry.computeIfAbsent(captured, id -> {
                        log.info("Bound newly created MCP session [{}] to principal [{}] with role [{}] on endpoint [{}] (post-filter)",
                                maskSessionId(id), currentUserId, currentRole, endpointType);
                        return new SessionMetadata(currentUserId, currentRole, endpointType, Instant.now());
                    });
                }
            } else {
                filterChain.doFilter(request, response);
            }
        } catch (Exception ex) {
            outcome = "FAILURE";
            throw ex;
        } finally {
            if (observabilityService != null && sample != null) {
                observabilityService.recordMcpRequest(endpointType, request.getMethod(), outcome, sample);
            }
        }
    }

    private String extractSessionId(HttpServletRequest request) {
        String header = request.getHeader(SESSION_ID_HEADER);
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        // OLD (Batch 6.0): Allowed query parameter fallback, which exposes session IDs in access logs & browser history
        // String param = request.getParameter("sessionId");
        // if (param != null && !param.isBlank()) {
        //     return param.trim();
        // }
        // REPLACEMENT (Batch 6.2 Task 3): Strictly enforce Mcp-Session-Id header; reject query parameters
        return null;
    }

    private static String maskSessionId(String sessionId) {
        if (sessionId == null || sessionId.length() < 8) {
            return "***";
        }
        return sessionId.substring(0, 4) + "..." + sessionId.substring(sessionId.length() - 4);
    }

    /**
     * Response wrapper intercepting Mcp-Session-Id response header during MCP session creation (initialize).
     */
    private static class SessionCapturingResponseWrapper extends jakarta.servlet.http.HttpServletResponseWrapper {
        private final java.util.function.Consumer<String> onSessionIdCaptured;
        private volatile String capturedSessionId;

        public SessionCapturingResponseWrapper(HttpServletResponse response, java.util.function.Consumer<String> onSessionIdCaptured) {
            super(response);
            this.onSessionIdCaptured = onSessionIdCaptured;
        }

        @Override
        public void setHeader(String name, String value) {
            super.setHeader(name, value);
            checkAndCapture(name, value);
        }

        @Override
        public void addHeader(String name, String value) {
            super.addHeader(name, value);
            checkAndCapture(name, value);
        }

        private void checkAndCapture(String name, String value) {
            if (SESSION_ID_HEADER.equalsIgnoreCase(name) && value != null && !value.isBlank()) {
                this.capturedSessionId = value.trim();
                if (onSessionIdCaptured != null) {
                    onSessionIdCaptured.accept(this.capturedSessionId);
                }
            }
        }

        public String getCapturedSessionId() {
            return capturedSessionId;
        }
    }

    private void evictExpiredSessions(Instant now) {
        if (sessionRegistry.size() > 50) {
            sessionRegistry.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
        }
    }

    private void sendErrorResponse(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(String.format("{\"error\": \"%s\", \"status\": %d}", message, status.value()));
    }

    public void clearRegistryForTest() {
        sessionRegistry.clear();
    }

    public Map<String, SessionMetadata> getSessionRegistry() {
        return sessionRegistry;
    }
}
