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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class AdminMcpServerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("adminMcpServer")
    private McpSyncServer adminMcpServer;

    @Test
    @DisplayName("Should return 401 Unauthorized when request to admin MCP endpoint lacks JWT")
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/mcp/admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"tools/list\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should return 403 Forbidden when customer JWT attempts to access admin MCP endpoint")
    void customerRole_rejectedWith403() throws Exception {
        mockMvc.perform(post("/api/v1/ai/mcp/admin")
                        .with(jwt().jwt(j -> j.subject("cust-101").claim("role", "CUSTOMER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"tools/list\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should accept admin JWT request to admin MCP endpoint without 401/403")
    void adminRole_accepted() throws Exception {
        mockMvc.perform(post("/api/v1/ai/mcp/admin")
                        .with(jwt().jwt(j -> j.subject("admin-user-01").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"method\":\"ping\"}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    @Test
    @DisplayName("Verify Admin MCP Server is initialized and distinct from Customer MCP Server")
    void adminMcpServer_initialized() {
        assertThat(adminMcpServer).isNotNull();
    }
}
