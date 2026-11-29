package com.shopverse.aiservice.mcp.client;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Service managing integration with external carrier/shipping Model Context Protocol (MCP) servers.
 *
 * Implements strict governance:
 * 1. Disabled by default unless explicitly configured via 'shopverse.mcp.client.carrier.enabled=true'.
 * 2. Explicit tool allowlist ('trackCarrierShipment', 'getEstimatedDelivery') prevents unvetted tools.
 * 3. Graceful degradation: if the external server is unreachable or times out, the service degrades
 *    silently without failing application startup or crashing the customer agent.
 * 4. Bounded connection and request timeouts (5 seconds).
 */
@Service
public class McpCarrierClientService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(McpCarrierClientService.class);
    private static final Set<String> APPROVED_CARRIER_TOOLS = Set.of(
            "trackCarrierShipment",
            "getEstimatedDelivery"
    );

    private final boolean enabled;
    private final String endpoint;
    private final Duration timeout;
    private McpSyncClient mcpSyncClient;

    @Autowired
    public McpCarrierClientService(
            @Value("${shopverse.mcp.client.carrier.enabled:false}") boolean enabled,
            @Value("${shopverse.mcp.client.carrier.endpoint:http://localhost:9099/mcp}") String endpoint,
            @Value("${shopverse.mcp.client.carrier.timeout-seconds:5}") int timeoutSeconds) {
        this.enabled = enabled;
        this.endpoint = endpoint;
        this.timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
    }

    // Visible for testing
    McpCarrierClientService(boolean enabled, String endpoint, Duration timeout, McpSyncClient mcpSyncClient) {
        this.enabled = enabled;
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.mcpSyncClient = mcpSyncClient;
    }

    /**
     * Discovers approved external carrier tools from the remote MCP server.
     * Returns an empty list if integration is disabled or if the remote server is unreachable.
     */
    public List<ToolCallback> getApprovedCarrierTools() {
        if (!enabled) {
            log.debug("External carrier MCP integration is disabled. Returning 0 external tools.");
            return Collections.emptyList();
        }

        try {
            ensureClientInitialized();
            if (mcpSyncClient == null) {
                return Collections.emptyList();
            }

            McpSchema.ListToolsResult toolsResult = mcpSyncClient.listTools();
            if (toolsResult == null || toolsResult.tools() == null) {
                return Collections.emptyList();
            }

            List<McpSchema.Tool> filteredTools = toolsResult.tools().stream()
                    .filter(tool -> APPROVED_CARRIER_TOOLS.contains(tool.name()))
                    .toList();

            log.info("Discovered [{}] tools from carrier MCP server, [{}] approved after allowlist filtering.",
                    toolsResult.tools().size(), filteredTools.size());

            if (filteredTools.isEmpty()) {
                return Collections.emptyList();
            }

            return McpToolUtils.getToolCallbacksFromSyncClients(mcpSyncClient).stream()
                    .filter(tc -> APPROVED_CARRIER_TOOLS.contains(tc.getToolDefinition().name()))
                    .toList();

        } catch (Exception ex) {
            log.warn("Failed to retrieve tools from external carrier MCP server at [{}]: {}. Degrading gracefully.",
                    endpoint, ex.getMessage());
            return Collections.emptyList();
        }
    }

    private synchronized void ensureClientInitialized() {
        if (mcpSyncClient != null) {
            return;
        }

        try {
            log.info("Connecting to external carrier MCP server at [{}] with timeout [{}]", endpoint, timeout);

            HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport.builder(endpoint)
                    .connectTimeout(timeout)
                    .build();

            McpSyncClient client = McpClient.sync(transport)
                    .clientInfo(new McpSchema.Implementation("ShopVerse AI Carrier Client", "1.0.0"))
                    .requestTimeout(timeout)
                    .initializationTimeout(timeout)
                    .build();

            client.initialize();
            this.mcpSyncClient = client;
            log.info("Successfully connected and initialized external carrier MCP client at [{}]", endpoint);

        } catch (Exception ex) {
            log.warn("Could not establish connection to external carrier MCP server at [{}]: {}. Client remains offline.",
                    endpoint, ex.getMessage());
            this.mcpSyncClient = null;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public Set<String> getApprovedTools() {
        return APPROVED_CARRIER_TOOLS;
    }

    @Override
    public void destroy() {
        if (mcpSyncClient != null) {
            try {
                mcpSyncClient.close();
                log.info("Closed external carrier MCP client.");
            } catch (Exception ex) {
                log.warn("Error closing external carrier MCP client: {}", ex.getMessage());
            }
        }
    }
}
