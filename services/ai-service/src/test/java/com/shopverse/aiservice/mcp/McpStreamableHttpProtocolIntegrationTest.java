package com.shopverse.aiservice.mcp;

import com.shopverse.aiservice.client.ProductServiceClient;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import com.shopverse.aiservice.config.TestAiConfig;
import com.shopverse.aiservice.mcp.security.McpSessionSecurityFilter;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * End-to-end integration test verifying real Model Context Protocol (MCP) Streamable HTTP
 * handshake, JSON-RPC tool discovery, tool execution, session ownership binding,
 * and security isolation against live WebMvc HTTP transport on a random port.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class McpStreamableHttpProtocolIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private McpSessionSecurityFilter sessionSecurityFilter;

    @MockitoBean
    private ProductServiceClient productServiceClient;

    private String baseUrl;
    private JacksonMcpJsonMapper mcpJsonMapper;

    @BeforeEach
    void setUp() {
        baseUrl = "http://localhost:" + port;
        tools.jackson.databind.json.JsonMapper jackson3Mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        mcpJsonMapper = new JacksonMcpJsonMapper(jackson3Mapper);

        // Mock product search response
        when(productServiceClient.searchProducts(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(new ProductSummaryDto(
                        101L,
                        "Wireless Noise-Canceling Headphones",
                        "High fidelity headphones",
                        "WH-1000",
                        new BigDecimal("199.99"),
                        15,
                        "Electronics",
                        "ACTIVE",
                        "2026-11-17T00:00:00Z"
                )));
        when(productServiceClient.searchProducts(anyString(), org.mockito.ArgumentMatchers.isNull(), anyInt()))
                .thenReturn(List.of(new ProductSummaryDto(
                        101L,
                        "Wireless Noise-Canceling Headphones",
                        "High fidelity headphones",
                        "WH-1000",
                        new BigDecimal("199.99"),
                        15,
                        "Electronics",
                        "ACTIVE",
                        "2026-11-17T00:00:00Z"
                )));
    }

    @Test
    @DisplayName("Full customer MCP lifecycle over real Streamable HTTP: initialize -> list tools -> execute tool -> verify isolation -> close")
    void customerMcpLifecycle_realStreamableHttp_success() {
        String customerJwt = McpTestJwtHelper.generateToken("cust-101", "ROLE_CUSTOMER");

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .header("Authorization", "Bearer " + customerJwt);

        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport.builder(baseUrl)
                .endpoint("/api/v1/ai/mcp/customer")
                .requestBuilder(reqBuilder)
                .jsonMapper(mcpJsonMapper)
                .build();

        McpSyncClient mcpClient = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("shopverse-test-client", "1.0.0"))
                .build();

        try {
            // 1. Initialize MCP handshake
            McpSchema.InitializeResult initResult = mcpClient.initialize();
            assertThat(initResult).isNotNull();
            assertThat(initResult.serverInfo().name()).contains("ShopVerse Customer MCP Server");
            assertThat(initResult.capabilities().tools()).isNotNull();

            // Verify immediate session binding in McpSessionSecurityFilter
            Map<String, McpSessionSecurityFilter.SessionMetadata> registry = sessionSecurityFilter.getSessionRegistry();
            assertThat(registry).isNotEmpty();
            McpSessionSecurityFilter.SessionMetadata sessionMeta = registry.values().stream()
                    .filter(m -> "cust-101".equals(m.userId()))
                    .findFirst()
                    .orElse(null);
            assertThat(sessionMeta).isNotNull();
            assertThat(sessionMeta.role()).isEqualTo("ROLE_CUSTOMER");
            assertThat(sessionMeta.endpointType()).isEqualTo("CUSTOMER");

            // 2. Discover tools
            McpSchema.ListToolsResult toolsResult = mcpClient.listTools();
            assertThat(toolsResult).isNotNull();
            List<String> toolNames = toolsResult.tools().stream().map(McpSchema.Tool::name).toList();
            assertThat(toolNames).contains("searchProducts", "lookupOrder");
            // Strict tool isolation: Admin SRE tools MUST NOT be visible on customer server
            assertThat(toolNames).doesNotContain("checkMicroserviceHealth", "queryPrometheusMetrics");

            // 3. Execute tool call via JSON-RPC
            McpSchema.CallToolRequest callRequest = new McpSchema.CallToolRequest(
                    "searchProducts",
                    Map.of("query", "wireless")
            );
            McpSchema.CallToolResult callResult = mcpClient.callTool(callRequest);
            assertThat(callResult).isNotNull();
            assertThat(callResult.isError()).isNotEqualTo(Boolean.TRUE);
            assertThat(callResult.content()).isNotEmpty();
            String resultContent = callResult.content().getFirst().toString();
            assertThat(resultContent).contains("Wireless Noise-Canceling Headphones");
            assertThat(resultContent).contains("WH-1000");

        } finally {
            // 4. Terminate session gracefully (HTTP DELETE)
            mcpClient.closeGracefully();
        }
    }

    @Test
    @DisplayName("Cross-user MCP session hijacking over real HTTP returns 403 Forbidden")
    void crossUserSessionHijacking_rejectedWith403() throws Exception {
        String customerAJwt = McpTestJwtHelper.generateToken("cust-alice", "ROLE_CUSTOMER");
        String customerBJwt = McpTestJwtHelper.generateToken("cust-bob", "ROLE_CUSTOMER");

        // Step 1: Customer A establishes a session via real MCP Streamable HTTP transport
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .header("Authorization", "Bearer " + customerAJwt);

        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport.builder(baseUrl)
                .endpoint("/api/v1/ai/mcp/customer")
                .requestBuilder(reqBuilder)
                .jsonMapper(mcpJsonMapper)
                .build();

        McpSyncClient aliceClient = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("alice-client", "1.0.0"))
                .build();

        try {
            aliceClient.initialize();
            String aliceSessionId = sessionSecurityFilter.getSessionRegistry().entrySet().stream()
                    .filter(e -> "cust-alice".equals(e.getValue().userId()))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Alice's session ID was not bound"));

            // Step 2: Customer B attempts to submit a request using Customer A's Mcp-Session-Id
            HttpClient httpClient = HttpClient.newHttpClient();
            String hijackPayload = "{\"jsonrpc\":\"2.0\",\"id\":\"hijack-2\",\"method\":\"tools/list\"}";
            HttpRequest hijackRequest = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/ai/mcp/customer"))
                    .header("Authorization", "Bearer " + customerBJwt)
                    .header("Mcp-Session-Id", aliceSessionId)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(hijackPayload))
                    .build();

            HttpResponse<String> hijackResponse = httpClient.send(hijackRequest, HttpResponse.BodyHandlers.ofString());
            assertThat(hijackResponse.statusCode()).isEqualTo(403);
            assertThat(hijackResponse.body()).contains("Cross-user MCP session access forbidden.");
        } finally {
            aliceClient.closeGracefully();
        }
    }

    @Test
    @DisplayName("Unauthenticated MCP request over real HTTP returns 401 Unauthorized")
    void unauthenticatedRequest_returns401() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        String initPayload = "{\"jsonrpc\":\"2.0\",\"id\":\"init-1\",\"method\":\"initialize\"," +
                "\"params\":{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{}," +
                "\"clientInfo\":{\"name\":\"unauth-client\",\"version\":\"1.0\"}}}";

        HttpRequest unauthRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/ai/mcp/customer"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(initPayload))
                .build();

        HttpResponse<String> response = httpClient.send(unauthRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("Admin MCP endpoint rejects customer JWT with 403 and allows admin JWT with diagnostic tools")
    void adminMcpEndpoint_rejectsCustomerJwt_andAllowsAdmin() throws Exception {
        String customerJwt = McpTestJwtHelper.generateToken("cust-charlie", "ROLE_CUSTOMER");
        String adminJwt = McpTestJwtHelper.generateToken("admin-dan", "ROLE_ADMIN");

        HttpClient httpClient = HttpClient.newHttpClient();
        String initPayload = "{\"jsonrpc\":\"2.0\",\"id\":\"init-1\",\"method\":\"initialize\"," +
                "\"params\":{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{}," +
                "\"clientInfo\":{\"name\":\"test-admin-client\",\"version\":\"1.0\"}}}";

        // 1. Customer JWT attempting to access Admin MCP endpoint is rejected with 403 Forbidden
        HttpRequest forbiddenRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/ai/mcp/admin"))
                .header("Authorization", "Bearer " + customerJwt)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(initPayload))
                .build();

        HttpResponse<String> forbiddenResponse = httpClient.send(forbiddenRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(forbiddenResponse.statusCode()).isEqualTo(403);

        // 2. Admin JWT connecting to Admin MCP endpoint succeeds
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .header("Authorization", "Bearer " + adminJwt);

        HttpClientStreamableHttpTransport adminTransport = HttpClientStreamableHttpTransport.builder(baseUrl)
                .endpoint("/api/v1/ai/mcp/admin")
                .requestBuilder(reqBuilder)
                .jsonMapper(mcpJsonMapper)
                .build();

        McpSyncClient adminClient = McpClient.sync(adminTransport)
                .clientInfo(new McpSchema.Implementation("admin-ops-client", "1.0.0"))
                .build();

        try {
            McpSchema.InitializeResult adminInit = adminClient.initialize();
            assertThat(adminInit).isNotNull();
            assertThat(adminInit.serverInfo().name()).contains("ShopVerse Admin Operations MCP Server");

            // Verify admin tools are exposed and customer tools are excluded
            McpSchema.ListToolsResult adminTools = adminClient.listTools();
            assertThat(adminTools).isNotNull();
            List<String> adminToolNames = adminTools.tools().stream().map(McpSchema.Tool::name).toList();
            assertThat(adminToolNames).contains("checkHealth", "probeMicroservices");
            assertThat(adminToolNames).doesNotContain("searchProducts", "lookupOrder");
        } finally {
            adminClient.closeGracefully();
        }
    }
}
