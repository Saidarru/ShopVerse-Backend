package com.shopverse.aiservice.mcp.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class McpSessionSecurityFilterTest {

    private McpSessionSecurityFilter filter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        filter = new McpSessionSecurityFilter();
        filter.clearRegistryForTest();
        filterChain = mock(FilterChain.class);
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should skip filtering for non-MCP paths")
    void shouldNotFilter_nonMcpPaths() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/ai/chat");
        assertThat(filter.shouldNotFilter(request)).isTrue();

        MockHttpServletRequest mcpRequest = new MockHttpServletRequest("GET", "/api/v1/ai/mcp/customer");
        assertThat(filter.shouldNotFilter(mcpRequest)).isFalse();
    }

    @Test
    @DisplayName("Should pass unauthenticated request through to Spring Security for standard 401 handling")
    void unauthenticatedRequest_passesThrough() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200); // Filter did not intervene
    }

    @Test
    @DisplayName("Should immediately capture and bind generated Mcp-Session-Id from response on initialize POST")
    void initializeRequest_capturesAndBindsSessionIdFromResponse() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        // Initialize request has no Mcp-Session-Id header
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // Simulate downstream MCP transport setting the Mcp-Session-Id header in response
        doAnswer(invocation -> {
            HttpServletResponse res = invocation.getArgument(1);
            res.setHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "session-gen-999");
            return null;
        }).when(filterChain).doFilter(any(), any());

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(any(), any());
        assertThat(filter.getSessionRegistry()).containsKey("session-gen-999");
        McpSessionSecurityFilter.SessionMetadata metadata = filter.getSessionRegistry().get("session-gen-999");
        assertThat(metadata.userId()).isEqualTo("cust-42");
        assertThat(metadata.role()).isEqualTo("ROLE_CUSTOMER");
        assertThat(metadata.endpointType()).isEqualTo("CUSTOMER");
    }

    @Test
    @DisplayName("Should reject request with 401 Unauthorized when presenting unknown or uninitialized session ID")
    void unknownSessionId_rejectedWith401() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        request.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "unregistered-session-id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("MCP session not found or expired");
        assertThat(filter.getSessionRegistry()).doesNotContainKey("unregistered-session-id");
    }

    @Test
    @DisplayName("Should allow subsequent requests with same session ID from same authenticated user")
    void subsequentRequest_sameUser_allowed() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        // Seed established session in registry
        filter.getSessionRegistry().put("session-abc-123",
                new McpSessionSecurityFilter.SessionMetadata("cust-42", "ROLE_CUSTOMER", "CUSTOMER", Instant.now()));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        request.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "session-abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Should reject request with 403 Forbidden when customer B attempts to use customer A's session ID")
    void crossUserSessionHijacking_rejectedWith403() throws ServletException, IOException {
        // Customer A owns the session
        filter.getSessionRegistry().put("shared-session-xyz",
                new McpSessionSecurityFilter.SessionMetadata("cust-A", "ROLE_CUSTOMER", "CUSTOMER", Instant.now()));

        // Customer B attempts to reuse Customer A's session ID
        authenticateAs("cust-B", "ROLE_CUSTOMER");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        request.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "shared-session-xyz");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Cross-user MCP session access forbidden.");
    }

    @Test
    @DisplayName("Should reject request with 403 Forbidden when customer session ID is presented to admin endpoint")
    void crossEndpointSessionAccess_rejectedWith403() throws ServletException, IOException {
        // Session created on CUSTOMER endpoint
        filter.getSessionRegistry().put("cust-session-777",
                new McpSessionSecurityFilter.SessionMetadata("admin-user", "ROLE_ADMIN", "CUSTOMER", Instant.now()));

        authenticateAs("admin-user", "ROLE_ADMIN");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/admin");
        request.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "cust-session-777");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("MCP session endpoint mismatch");
    }

    @Test
    @DisplayName("Should reject request with 400 Bad Request when non-POST request lacks Mcp-Session-Id header")
    void nonPostWithoutSessionHeader_rejectedWith400() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        MockHttpServletRequest getRequest = new MockHttpServletRequest("GET", "/api/v1/ai/mcp/customer");
        MockHttpServletResponse getResponse = new MockHttpServletResponse();

        filter.doFilter(getRequest, getResponse, filterChain);

        assertThat(getResponse.getStatus()).isEqualTo(400);
        assertThat(getResponse.getContentAsString()).contains("Mcp-Session-Id header is required");

        // Ensure query parameter does not bypass the header check (Task 3)
        MockHttpServletRequest queryParamRequest = new MockHttpServletRequest("GET", "/api/v1/ai/mcp/customer");
        queryParamRequest.setParameter("sessionId", "sneaky-param");
        MockHttpServletResponse queryParamResponse = new MockHttpServletResponse();

        filter.doFilter(queryParamRequest, queryParamResponse, filterChain);

        assertThat(queryParamResponse.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("Should reject request with 401 Unauthorized when session has expired")
    void expiredSession_rejectedWith401() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        // Seed expired session into registry (> 300s old)
        Instant expiredTime = Instant.now().minusSeconds(400);
        filter.getSessionRegistry().put("expired-session",
                new McpSessionSecurityFilter.SessionMetadata("cust-42", "ROLE_CUSTOMER", "CUSTOMER", expiredTime));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/mcp/customer");
        request.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "expired-session");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("MCP session has expired");
        assertThat(filter.getSessionRegistry()).doesNotContainKey("expired-session");
    }

    @Test
    @DisplayName("Should evict session from registry when receiving HTTP DELETE")
    void deleteRequest_evictsSession() throws ServletException, IOException {
        authenticateAs("cust-42", "ROLE_CUSTOMER");

        // Establish session
        filter.getSessionRegistry().put("session-to-delete",
                new McpSessionSecurityFilter.SessionMetadata("cust-42", "ROLE_CUSTOMER", "CUSTOMER", Instant.now()));

        MockHttpServletRequest deleteRequest = new MockHttpServletRequest("DELETE", "/api/v1/ai/mcp/customer");
        deleteRequest.addHeader(McpSessionSecurityFilter.SESSION_ID_HEADER, "session-to-delete");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(deleteRequest, response, filterChain);

        verify(filterChain).doFilter(deleteRequest, response);
        assertThat(filter.getSessionRegistry()).doesNotContainKey("session-to-delete");
    }

    private void authenticateAs(String username, String role) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
