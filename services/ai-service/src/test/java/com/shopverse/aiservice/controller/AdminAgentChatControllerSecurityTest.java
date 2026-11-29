package com.shopverse.aiservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.service.AdminAgentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AdminAgentChatController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class AdminAgentChatControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AdminAgentService adminAgentService;

    @Test
    @DisplayName("Should return 401 Unauthorized when admin agent request lacks Bearer token")
    void unauthenticatedRequest_rejectedWith401() throws Exception {
        ChatRequest request = new ChatRequest("Diagnose services", null);

        mockMvc.perform(post("/api/v1/ai/admin/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should return 403 Forbidden when caller possesses only ROLE_CUSTOMER")
    void customerRole_rejectedWith403() throws Exception {
        ChatRequest request = new ChatRequest("Check service health", null);

        mockMvc.perform(post("/api/v1/ai/admin/agent/chat")
                        .with(jwt().jwt(builder -> builder
                                .subject("customer-user-1")
                                .claim("roles", List.of("ROLE_CUSTOMER"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should return 200 OK when caller possesses ROLE_ADMIN")
    void adminRole_successWith200() throws Exception {
        UUID conversationId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Analyze Kafka health", null);
        ChatResponse expectedResponse = ChatResponse.of(
                conversationId,
                "All 8 microservices and Kafka cluster are healthy.",
                false,
                List.of("Admin Operations Telemetry")
        );

        when(adminAgentService.chat(any(ChatRequest.class), eq("admin-user-1")))
                .thenReturn(expectedResponse);

        mockMvc.perform(post("/api/v1/ai/admin/agent/chat")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user-1")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId.toString()))
                .andExpect(jsonPath("$.response").value("All 8 microservices and Kafka cluster are healthy."));
    }

    @Test
    @DisplayName("Should return 400 Bad Request when request body is blank")
    void blankMessage_returns400() throws Exception {
        ChatRequest invalidRequest = new ChatRequest("", null);

        mockMvc.perform(post("/api/v1/ai/admin/agent/chat")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user-1")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }
}
