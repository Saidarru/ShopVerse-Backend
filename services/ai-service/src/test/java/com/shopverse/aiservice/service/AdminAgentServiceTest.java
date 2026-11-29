package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.tool.admin.AdminToolRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminAgentServiceTest {

    @Mock
    private ChatClient chatClient;

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private ConversationMemoryService conversationMemoryService;

    @Mock
    private AdminToolRegistry adminToolRegistry;

    @Mock
    private ConversationTransactionService conversationTransactionService;

    private ConversationContextManager conversationContextManager;
    private AdminAgentService adminAgentService;

    @BeforeEach
    void setUp() {
        conversationContextManager = new ConversationContextManager(10, 12000, 3000);
        org.mockito.Mockito.lenient().when(adminToolRegistry.getSecuredToolCallbacks(any()))
                .thenReturn(new ToolCallback[0]);

        adminAgentService = new AdminAgentService(
                chatClient,
                conversationRepository,
                conversationMemoryService,
                conversationContextManager,
                adminToolRegistry,
                conversationTransactionService
        );
    }

    @Test
    @DisplayName("Should execute admin diagnostic turn with short transactions outside LLM call")
    void adminChat_success_executesOutsideTransaction() {
        String adminId = "admin-sre";
        UUID convId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Check health of all services", convId);

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);

        when(conversationTransactionService.initializeUserTurn(eq(convId), eq(adminId), anyString(), eq(AgentType.ADMIN_OPS)))
                .thenReturn(new ConversationTransactionService.UserTurnResult(convId, adminId, AgentType.ADMIN_OPS, Instant.now()));
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.content()).thenReturn("All 8 microservices are UP and healthy.");
        when(conversationTransactionService.recordAssistantTurn(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Instant.now());

        ChatResponse response = adminAgentService.chat(request, adminId);

        assertThat(response).isNotNull();
        assertThat(response.conversationId()).isEqualTo(convId);
        assertThat(response.response()).contains("All 8 microservices are UP");

        verify(conversationTransactionService).initializeUserTurn(convId, adminId, "Check health of all services", AgentType.ADMIN_OPS);
        verify(conversationTransactionService).recordAssistantTurn(eq(convId), any(), eq("All 8 microservices are UP and healthy."), eq("COMPLETED"), anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("Should handle 429 daily quota exhaustion gracefully and record classified error turn")
    void adminChat_quotaExhausted_recordsClassifiedErrorTurn() {
        String adminId = "admin-sre";
        UUID convId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Diagnose database latency", convId);

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);

        when(conversationTransactionService.initializeUserTurn(eq(convId), eq(adminId), anyString(), eq(AgentType.ADMIN_OPS)))
                .thenReturn(new ConversationTransactionService.UserTurnResult(convId, adminId, AgentType.ADMIN_OPS, Instant.now()));
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenThrow(new RuntimeException(
                "429 Too Many Requests: [Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 20, model: gemini-3.6-flash]"
        ));
        when(conversationTransactionService.recordAssistantTurn(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Instant.now());

        ChatResponse response = adminAgentService.chat(request, adminId);

        assertThat(response).isNotNull();
        assertThat(response.response()).contains("AI service usage limit has been reached. Please try again after the quota resets.");

        // Verifies user turn was saved and classified assistant error turn was recorded
        verify(conversationTransactionService).initializeUserTurn(convId, adminId, "Diagnose database latency", AgentType.ADMIN_OPS);
        verify(conversationTransactionService).recordAssistantTurn(eq(convId), any(), org.mockito.ArgumentMatchers.contains("AI service usage limit has been reached"), eq("FAILED"), anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("Package D: Admin agent system prompt enforces SQL prohibition and operational business tools")
    void adminChat_systemPromptContainsSqlProhibitionAndOperationalTools() {
        String adminId = "admin-ops";
        UUID convId = UUID.randomUUID();
        ChatRequest request = new ChatRequest("Show me failed orders and payment metrics", convId);

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);

        when(conversationTransactionService.initializeUserTurn(eq(convId), eq(adminId), anyString(), eq(AgentType.ADMIN_OPS)))
                .thenReturn(new ConversationTransactionService.UserTurnResult(convId, adminId, AgentType.ADMIN_OPS, Instant.now()));
        when(chatClient.prompt()).thenReturn(requestSpec);

        org.mockito.ArgumentCaptor<String> promptCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        when(requestSpec.system(promptCaptor.capture())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.content()).thenReturn("Here is the failed order summary.");
        when(conversationTransactionService.recordAssistantTurn(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Instant.now());

        ChatResponse response = adminAgentService.chat(request, adminId);

        assertThat(response).isNotNull();
        String systemPrompt = promptCaptor.getValue();
        assertThat(systemPrompt).contains("SQL GENERATION PROHIBITION");
        assertThat(systemPrompt).contains("You must NEVER generate, output, suggest, or write SQL queries");
        assertThat(systemPrompt).contains("getOrderMetrics");
        assertThat(systemPrompt).contains("searchAdminOrders");
        assertThat(systemPrompt).contains("getFailedAndStuckOrdersSummary");
        assertThat(systemPrompt).contains("getProductInventoryMetrics");
        assertThat(systemPrompt).contains("getLowStockProducts");
        assertThat(systemPrompt).contains("getPaymentMetrics");
    }

    @Test
    @DisplayName("Should reject blank admin user id")
    void adminChat_blankUser_throwsException() {
        ChatRequest request = new ChatRequest("Check health", null);
        assertThatThrownBy(() -> adminAgentService.chat(request, "  "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
