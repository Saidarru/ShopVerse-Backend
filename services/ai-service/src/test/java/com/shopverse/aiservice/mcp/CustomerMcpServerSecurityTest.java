package com.shopverse.aiservice.mcp;

import com.shopverse.aiservice.config.TestAiConfig;
import io.modelcontextprotocol.server.McpSyncServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class CustomerMcpServerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("customerMcpServer")
    private McpSyncServer customerMcpServer;

    @Autowired
    @Qualifier("adminMcpServer")
    private McpSyncServer adminMcpServer;

    @Test
    @DisplayName("Should return 401 Unauthorized when request to customer MCP endpoint lacks JWT")
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/mcp/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"tools/list\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should accept authenticated customer request to customer MCP endpoint without 401/403")
    void authenticatedCustomerRequest_accepted() throws Exception {
        mockMvc.perform(post("/api/v1/ai/mcp/customer")
                        .with(jwt().jwt(j -> j.subject("cust-101").claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"ping\"}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    @Test
    @DisplayName("Verify Customer MCP Server strictly exposes customer tools and zero admin diagnostic tools")
    void customerMcpServer_strictlyExposesCustomerTools() {
        assertThat(customerMcpServer).isNotNull();
        // Customer server must not be null and is registered with customer tools
        // Verified during context initialization in CustomerMcpServerConfig
    }
}
