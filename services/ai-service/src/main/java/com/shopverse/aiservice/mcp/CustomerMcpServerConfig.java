package com.shopverse.aiservice.mcp;

import com.shopverse.aiservice.tool.customer.CustomerToolRegistry;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import java.util.Arrays;
import java.util.List;

/**
 * Programmatic MCP Server configuration exposing customer-facing tools
 * via Streamable HTTP WebMVC transport at /api/v1/ai/mcp/customer.
 *
 * Guarantees strict tool isolation:
 * Only ProductSearchTool and OrderLookupTool are exposed.
 * Admin diagnostic tools are structurally excluded.
 */
@Configuration
@ConditionalOnProperty(name = "shopverse.mcp.customer.enabled", havingValue = "true", matchIfMissing = true)
public class CustomerMcpServerConfig {

    private static final Logger log = LoggerFactory.getLogger(CustomerMcpServerConfig.class);

    @Value("${shopverse.mcp.customer.endpoint:/api/v1/ai/mcp/customer}")
    private String customerEndpoint;

    @Value("${shopverse.mcp.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private String allowedOrigins;

    // OLD: @Value("${shopverse.mcp.allowed-hosts:localhost,127.0.0.1,localhost:8087,localhost:8080}")
    // REPLACEMENT (Batch 6.2): Support wildcard local ports (localhost:*, 127.0.0.1:*) for random test ports while preserving DNS-rebinding protection
    @Value("${shopverse.mcp.allowed-hosts:localhost,127.0.0.1,localhost:*,127.0.0.1:*,localhost:8087,localhost:8080}")
    private String allowedHosts;

    @Bean
    public WebMvcStreamableServerTransportProvider customerTransportProvider() {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        List<String> hosts = Arrays.stream(allowedHosts.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        DefaultServerTransportSecurityValidator securityValidator = DefaultServerTransportSecurityValidator.builder()
                .allowedOrigins(origins)
                .allowedHosts(hosts)
                .build();

        tools.jackson.databind.json.JsonMapper jackson3Mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        JacksonMcpJsonMapper mcpJsonMapper = new JacksonMcpJsonMapper(jackson3Mapper);

        log.info("Initializing Customer MCP Streamable HTTP Transport at endpoint [{}] with allowed origins {}",
                customerEndpoint, origins);

        return WebMvcStreamableServerTransportProvider.builder()
                .mcpEndpoint(customerEndpoint)
                .jsonMapper(mcpJsonMapper)
                .securityValidator(securityValidator)
                .build();
    }

    @Bean(destroyMethod = "closeGracefully")
    public McpSyncServer customerMcpServer(
            WebMvcStreamableServerTransportProvider customerTransportProvider,
            CustomerToolRegistry customerToolRegistry) {

        ToolCallback[] customerCallbacks = customerToolRegistry.getToolCallbacksForRegistration();
        List<McpServerFeatures.SyncToolSpecification> toolSpecs =
                McpToolUtils.toSyncToolSpecification(List.of(customerCallbacks));

        log.info("Registering [{}] customer tools in Customer MCP Server: {}",
                toolSpecs.size(),
                toolSpecs.stream().map(s -> s.tool().name()).toList());

        return McpServer.sync(customerTransportProvider)
                .serverInfo("ShopVerse Customer MCP Server", "1.0.0")
                .instructions("Customer Shopping & Order Assistant MCP Server for ShopVerse Platform")
                .tools(toolSpecs)
                .build();
    }

    @Bean
    public RouterFunction<ServerResponse> customerMcpRouterFunction(
            WebMvcStreamableServerTransportProvider customerTransportProvider,
            McpSyncServer customerMcpServer) {
        // customerMcpServer reference ensures initialization before router exposure
        return customerTransportProvider.getRouterFunction();
    }
}
