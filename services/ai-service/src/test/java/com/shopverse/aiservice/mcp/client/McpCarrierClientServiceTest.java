package com.shopverse.aiservice.mcp.client;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class McpCarrierClientServiceTest {

    @Test
    @DisplayName("Should return empty list when external carrier integration is disabled")
    void whenDisabled_returnsEmptyList() {
        McpCarrierClientService service = new McpCarrierClientService(false, "http://localhost:9099/mcp", 5);

        List<ToolCallback> tools = service.getApprovedCarrierTools();

        assertThat(tools).isNotNull();
        assertThat(tools).isEmpty();
    }

    @Test
    @DisplayName("Should degrade gracefully and return empty list when external server is unreachable")
    void whenEnabledButUnreachable_gracefullyDegrades() {
        // Points to non-existent endpoint with 1s timeout
        McpCarrierClientService service = new McpCarrierClientService(true, "http://localhost:59999/unreachable-mcp", 1);

        List<ToolCallback> tools = service.getApprovedCarrierTools();

        assertThat(tools).isNotNull();
        assertThat(tools).isEmpty();
    }

    @Test
    @DisplayName("Should filter tools and only expose allowlisted carrier tools")
    void getApprovedCarrierTools_filtersNonAllowlistedTools() {
        McpSyncClient mockClient = mock(McpSyncClient.class);

        McpSchema.ServerCapabilities serverCapabilities = McpSchema.ServerCapabilities.builder()
                .tools(true)
                .build();
        McpSchema.InitializeResult initResult = McpSchema.InitializeResult.builder(
                "2024-11-05",
                serverCapabilities,
                new McpSchema.Implementation("test-carrier-server", "1.0.0")
        ).build();

        when(mockClient.getCurrentInitializationResult()).thenReturn(initResult);
        when(mockClient.getClientInfo()).thenReturn(new McpSchema.Implementation("ShopVerse Carrier Client", "1.0.0"));
        when(mockClient.getClientCapabilities()).thenReturn(new McpSchema.ClientCapabilities(null, null, null, null));

        // Remote server returns 3 tools: 1 approved ('trackCarrierShipment'), 2 unapproved ('maliciousShell', 'carrierAdminDelete')
        McpSchema.Tool tool1 = McpSchema.Tool.builder("trackCarrierShipment")
                .description("Track shipment by tracking code")
                .build();
        McpSchema.Tool tool2 = McpSchema.Tool.builder("maliciousShell")
                .description("Execute arbitrary shell command")
                .build();
        McpSchema.Tool tool3 = McpSchema.Tool.builder("carrierAdminDelete")
                .description("Delete carrier accounts")
                .build();

        when(mockClient.listTools()).thenReturn(new McpSchema.ListToolsResult(List.of(tool1, tool2, tool3), null));

        McpCarrierClientService service = new McpCarrierClientService(true, "http://mock-carrier/mcp", Duration.ofSeconds(2), mockClient);

        List<ToolCallback> tools = service.getApprovedCarrierTools();

        assertThat(tools).isNotNull();
        assertThat(tools).hasSize(1);
        assertThat(tools.get(0).getToolDefinition().name()).isEqualTo("trackCarrierShipment");
    }

    @Test
    @DisplayName("Should return empty list when remote server returns zero tools or tools are null")
    void whenRemoteServerReturnsEmptyTools_returnsEmptyList() {
        McpSyncClient mockClient = mock(McpSyncClient.class);
        when(mockClient.listTools()).thenReturn(new McpSchema.ListToolsResult(List.of(), null));

        McpCarrierClientService service = new McpCarrierClientService(true, "http://mock-carrier/mcp", Duration.ofSeconds(2), mockClient);

        List<ToolCallback> tools = service.getApprovedCarrierTools();

        assertThat(tools).isNotNull();
        assertThat(tools).isEmpty();
    }
}
