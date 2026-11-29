package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.exception.AiProviderException;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.resilience.AiResilienceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.cache.CacheManager;

import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Gemini Failure & Graceful Fallback Tests")
class GeminiFailureFallbackTest {

    private ChatClient chatClient;
    private ConversationRepository conversationRepository;
    private ConversationTransactionService conversationTransactionService;
    private AiResilienceService resilienceService;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class);
        conversationRepository = mock(ConversationRepository.class);
        conversationTransactionService = mock(ConversationTransactionService.class);
        when(conversationTransactionService.recordAssistantTurn(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Instant.now());
        resilienceService = new AiResilienceService(50.0f, 4, 1, 2, 1, 10L, 2, true);
    }

    @Test
    @DisplayName("Should return graceful fallback response on provider failure when fallback is enabled")
    void shouldReturnGracefulFallbackOnProviderFailure() {
        UUID conversationId = UUID.randomUUID();
        Conversation conv = new Conversation("user-1", "Test Conv", AgentType.CUSTOMER);
        ConversationTransactionService.UserTurnResult userTurn =
                new ConversationTransactionService.UserTurnResult(conversationId, "user-1", AgentType.CUSTOMER, Instant.now(), conv);

        when(conversationTransactionService.initializeUserTurn(any(), eq("user-1"), anyString(), eq(AgentType.CUSTOMER)))
                .thenReturn(userTurn);

        // ChatClient prompt throws timeout
        ChatClient.ChatClientRequestSpec promptSpec = mock(ChatClient.ChatClientRequestSpec.class);
        when(chatClient.prompt()).thenReturn(promptSpec);
        when(promptSpec.system(anyString())).thenReturn(promptSpec);
        when(promptSpec.user(anyString())).thenReturn(promptSpec);
        when(promptSpec.call()).thenThrow(new RuntimeException("read timeout", new SocketTimeoutException("Read timed out")));

        ChatService chatService = new ChatService(
                chatClient, conversationRepository, null, null,
                null, null, null, null,
                new PromptSafetyValidator(), conversationTransactionService,
                resilienceService, true
        );

        ChatRequest request = new ChatRequest("Recommend a phone under $500", conversationId);
        ChatResponse response = chatService.chat(request, "user-1");

        assertThat(response).isNotNull();
        assertThat(response.conversationId()).isEqualTo(conversationId);
        // Returns friendly classified message rather than throwing 503
        assertThat(response.response()).isNotBlank();
        verify(conversationTransactionService).recordAssistantTurn(eq(conversationId), any(), anyString(), eq("FAILED"), anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("Should throw AiProviderException when fallback is explicitly disabled")
    void shouldThrowAiProviderExceptionWhenFallbackDisabled() {
        UUID conversationId = UUID.randomUUID();
        Conversation conv = new Conversation("user-2", "Test Conv", AgentType.CUSTOMER);
        ConversationTransactionService.UserTurnResult userTurn =
                new ConversationTransactionService.UserTurnResult(conversationId, "user-2", AgentType.CUSTOMER, Instant.now(), conv);

        when(conversationTransactionService.initializeUserTurn(any(), eq("user-2"), anyString(), eq(AgentType.CUSTOMER)))
                .thenReturn(userTurn);

        ChatClient.ChatClientRequestSpec promptSpec = mock(ChatClient.ChatClientRequestSpec.class);
        when(chatClient.prompt()).thenReturn(promptSpec);
        when(promptSpec.system(anyString())).thenReturn(promptSpec);
        when(promptSpec.user(anyString())).thenReturn(promptSpec);
        when(promptSpec.call()).thenThrow(new RuntimeException("network down", new SocketTimeoutException("connect timed out")));

        ChatService chatService = new ChatService(
                chatClient, conversationRepository, null, null,
                null, null, null, null,
                new PromptSafetyValidator(), conversationTransactionService,
                resilienceService, false
        );

        ChatRequest request = new ChatRequest("What is my order status?", conversationId);
        assertThatThrownBy(() -> chatService.chat(request, "user-2"))
                .isInstanceOf(AiProviderException.class);
    }
}
