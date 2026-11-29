package com.shopverse.aiservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.dto.ConversationDetailDto;
import com.shopverse.aiservice.dto.CreateConversationRequest;
import com.shopverse.aiservice.dto.RenameConversationRequest;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.exception.UnauthorizedConversationAccessException;
import com.shopverse.aiservice.service.ChatService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ChatController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class ChatControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatService chatService;

    @Test
    @DisplayName("Should return 401 Unauthorized when request lacks Bearer token")
    void unauthenticatedRequest_rejectedWith401() throws Exception {
        ChatRequest request = new ChatRequest("Hello", null);

        mockMvc.perform(post("/api/v1/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should accept request and return 200 OK when authenticated with valid JWT")
    void validJwtRequest_success() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Show me wireless headphones", null);
        ChatResponse response = ChatResponse.of(convId, "Here are our top wireless headphones.", false);

        when(chatService.chat(any(ChatRequest.class), eq(userId))).thenReturn(response);

        mockMvc.perform(post("/api/v1/ai/chat")
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(convId.toString()))
                .andExpect(jsonPath("$.response").value("Here are our top wireless headphones."))
                .andExpect(jsonPath("$.role").value("assistant"))
                .andExpect(jsonPath("$.cached").value(false));
    }

    @Test
    @DisplayName("Should return 400 Bad Request when message is blank")
    void blankMessage_rejectedWith400() throws Exception {
        ChatRequest request = new ChatRequest("   ", null);

        mockMvc.perform(post("/api/v1/ai/chat")
                        .with(jwt().jwt(j -> j.subject("customer-123")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    @DisplayName("Should return 400 Bad Request when message exceeds 2000 characters")
    void messageExceeds2000Chars_rejectedWith400() throws Exception {
        String longMessage = "a".repeat(2001);
        ChatRequest request = new ChatRequest(longMessage, null);

        mockMvc.perform(post("/api/v1/ai/chat")
                        .with(jwt().jwt(j -> j.subject("customer-123")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("Should return 403 Forbidden when user attempts to access another user's conversation")
    void crossUserAccess_returns403() throws Exception {
        String attacker = "attacker-456";
        UUID convId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Access stolen chat", convId);

        when(chatService.chat(any(ChatRequest.class), eq(attacker)))
                .thenThrow(new UnauthorizedConversationAccessException(convId));

        mockMvc.perform(post("/api/v1/ai/chat")
                        .with(jwt().jwt(j -> j.subject(attacker)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Access denied: Conversation does not exist or access is forbidden."));
    }

    @Test
    @DisplayName("POST /api/v1/ai/conversations - Should return 401 when unauthenticated")
    void createConversation_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/conversations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/ai/conversations - Should create conversation and return 201 Created")
    void createConversation_authenticated_returns201() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();
        ConversationDetailDto detail = new ConversationDetailDto(
                convId, "My New Chat", "CUSTOMER", Instant.now(), Instant.now(), List.of());

        when(chatService.createConversation(eq(userId), eq("My New Chat"))).thenReturn(detail);

        mockMvc.perform(post("/api/v1/ai/conversations")
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateConversationRequest("My New Chat"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(convId.toString()))
                .andExpect(jsonPath("$.title").value("My New Chat"))
                .andExpect(jsonPath("$.agentType").value("CUSTOMER"));
    }

    @Test
    @DisplayName("PATCH /api/v1/ai/conversations/{id}/title - Should rename and return 200 OK")
    void renameConversation_authenticated_returns200() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();
        ConversationDetailDto detail = new ConversationDetailDto(
                convId, "Renamed Chat", "CUSTOMER", Instant.now(), Instant.now(), List.of());

        when(chatService.renameConversation(eq(convId), eq(userId), eq("Renamed Chat"))).thenReturn(detail);

        mockMvc.perform(patch("/api/v1/ai/conversations/{id}/title", convId)
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RenameConversationRequest("Renamed Chat"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(convId.toString()))
                .andExpect(jsonPath("$.title").value("Renamed Chat"));
    }

    @Test
    @DisplayName("PATCH /api/v1/ai/conversations/{id} - Should support direct ID endpoint and return 200 OK")
    void renameConversation_directIdEndpoint_returns200() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();
        ConversationDetailDto detail = new ConversationDetailDto(
                convId, "Direct Renamed", "CUSTOMER", Instant.now(), Instant.now(), List.of());

        when(chatService.renameConversation(eq(convId), eq(userId), eq("Direct Renamed"))).thenReturn(detail);

        mockMvc.perform(patch("/api/v1/ai/conversations/{id}", convId)
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RenameConversationRequest("Direct Renamed"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(convId.toString()))
                .andExpect(jsonPath("$.title").value("Direct Renamed"));
    }

    @Test
    @DisplayName("PATCH /api/v1/ai/conversations/{id} - Blank title rejected with 400")
    void renameConversation_blankTitle_returns400() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();

        mockMvc.perform(patch("/api/v1/ai/conversations/{id}", convId)
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RenameConversationRequest("   "))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE /api/v1/ai/conversations/{id} - Should return 401 when unauthenticated")
    void archiveConversation_unauthenticated_returns401() throws Exception {
        mockMvc.perform(delete("/api/v1/ai/conversations/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("DELETE /api/v1/ai/conversations/{id} - Should archive and return 204 No Content")
    void archiveConversation_authenticated_returns204() throws Exception {
        String userId = "customer-123";
        UUID convId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/ai/conversations/{id}", convId)
                        .with(jwt().jwt(j -> j.subject(userId).claim("role", "CUSTOMER"))))
                .andExpect(status().isNoContent());

        verify(chatService).archiveConversation(eq(convId), eq(userId));
    }
}
