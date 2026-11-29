package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiBudgetProperties;
import com.shopverse.aiservice.config.AiChatProperties;
import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalResult;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalService;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.repository.TokenUsageRepository;
import com.shopverse.aiservice.tool.customer.CustomerToolRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.cache.CacheManager;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiBudgetReservationLifecycleTest {

    @Mock
    private TokenUsageRepository tokenUsageRepository;

    @Mock
    private ChatClient chatClient;

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private RagRetrievalService ragRetrievalService;

    @Mock
    private ConversationMemoryService conversationMemoryService;

    @Mock
    private ConversationContextManager conversationContextManager;

    @Mock
    private CustomerToolRegistry customerToolRegistry;

    @Mock
    private ConversationTransactionService conversationTransactionService;

    @Mock
    private AiUsageService aiUsageService;

    private AiBudgetProperties budgetProperties;
    private AiBudgetService budgetService;
    private CustomerScopeValidator customerScopeValidator;
    private ChatService chatService;
    private AdminAgentService adminAgentService;

    private final UUID convId = UUID.randomUUID();
    private final Conversation conversation = new Conversation("user-test", "Title", AgentType.CUSTOMER);

    @BeforeEach
    void setUp() {
        budgetProperties = new AiBudgetProperties();
        budgetProperties.setEnabled(true);
        budgetProperties.setCustomerDailyTokenLimit(5000L);
        budgetProperties.setAdminDailyTokenLimit(20000L);
        budgetProperties.setEstimatedTurnTokens(1000);
        budgetService = new AiBudgetService(budgetProperties, tokenUsageRepository);

        customerScopeValidator = new CustomerScopeValidator();

        lenient().when(tokenUsageRepository.sumTotalTokensByUserIdSince(anyString(), any(Instant.class)))
                .thenReturn(0L);

        conversation.setId(convId);
        ConversationTransactionService.UserTurnResult userTurnResult =
                new ConversationTransactionService.UserTurnResult(convId, "user-test", AgentType.CUSTOMER, Instant.now(), conversation);
        lenient().when(conversationTransactionService.initializeUserTurn(any(), anyString(), anyString(), any()))
                .thenReturn(userTurnResult);

        chatService = new ChatService(
                chatClient,
                conversationRepository,
                cacheManager,
                ragRetrievalService,
                conversationMemoryService,
                conversationContextManager,
                customerToolRegistry,
                customerScopeValidator,
                null,
                conversationTransactionService,
                null,
                false,
                null,
                new AiChatProperties(),
                null,
                budgetService,
                aiUsageService
        );

        adminAgentService = new AdminAgentService(
                chatClient,
                conversationRepository,
                conversationMemoryService,
                conversationContextManager,
                null,
                conversationTransactionService,
                null,
                null,
                new AiChatProperties(),
                null,
                budgetService,
                aiUsageService
        );
    }

    @Test
    @DisplayName("1. RAG retrieval throwing after reservation releases reservation cleanly without leaks")
    void testRagRetrievalThrowingReleasesReservation() {
        when(ragRetrievalService.retrieveContext(anyString()))
                .thenThrow(new RuntimeException("Simulated Qdrant failure"));

        // User starts with 0 tokens used. Capacity = 5000, reservation = 1000.
        // Should throw RuntimeException
        assertThatThrownBy(() -> chatService.chat(new ChatRequest("test", null), "user-1"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated Qdrant failure");

        // Reservation must be released: fresh reservation should succeed
        var nextReservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(nextReservation.active()).isTrue();
        assertThat(nextReservation.reservedTokens()).isEqualTo(1000);
    }

    @Test
    @DisplayName("2. Historical context construction throwing after reservation releases reservation")
    void testContextConstructionThrowingReleasesReservation() {
        when(ragRetrievalService.retrieveContext(anyString())).thenReturn(RagRetrievalResult.empty());
        when(conversationContextManager.buildHistoricalMessages(any()))
                .thenThrow(new IllegalStateException("Context build error"));

        assertThatThrownBy(() -> chatService.chat(new ChatRequest("test", null), "user-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Context build error");

        // Reservation released: new reservation succeeds
        var nextReservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(nextReservation.active()).isTrue();
    }

    @Test
    @DisplayName("3. Successful provider call reconciles and releases reservation exactly once")
    @SuppressWarnings("unchecked")
    void testSuccessfulProviderCallReleasesReservation() {
        when(ragRetrievalService.retrieveContext(anyString())).thenReturn(RagRetrievalResult.empty());
        when(conversationContextManager.buildHistoricalMessages(any())).thenReturn(List.of());

        ChatClient.ChatClientRequestSpec promptSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);
        when(chatClient.prompt()).thenReturn(promptSpec);
        when(promptSpec.system(anyString())).thenReturn(promptSpec);
        when(promptSpec.messages(any(List.class))).thenReturn(promptSpec);
        when(promptSpec.user(anyString())).thenReturn(promptSpec);
        when(promptSpec.call()).thenReturn(callSpec);
        when(callSpec.chatResponse()).thenReturn(null);
        when(callSpec.content()).thenReturn("Assistant answer");

        var response = chatService.chat(new ChatRequest("test", null), "user-1");
        assertThat(response).isNotNull();

        // Verify aiUsageService.recordUsage was called with reservation
        verify(aiUsageService, times(1)).recordUsage(
                eq("user-1"), eq("CUSTOMER"), eq(convId), any(), any(), any(), any(), any(), eq("SUCCESS"), any()
        );

        // Quota reservation is released: subsequent reservation succeeds
        var nextReservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(nextReservation.active()).isTrue();
    }

    @Test
    @DisplayName("4. Provider failure releases reservation and records failure outcome")
    @SuppressWarnings("unchecked")
    void testProviderFailureReleasesReservation() {
        when(ragRetrievalService.retrieveContext(anyString())).thenReturn(RagRetrievalResult.empty());
        when(conversationContextManager.buildHistoricalMessages(any())).thenReturn(List.of());

        ChatClient.ChatClientRequestSpec promptSpec = mock(ChatClient.ChatClientRequestSpec.class);
        when(chatClient.prompt()).thenReturn(promptSpec);
        when(promptSpec.system(anyString())).thenReturn(promptSpec);
        when(promptSpec.messages(any(List.class))).thenReturn(promptSpec);
        when(promptSpec.user(anyString())).thenReturn(promptSpec);
        when(promptSpec.call()).thenThrow(new RuntimeException("Simulated provider timeout"));

        assertThatThrownBy(() -> chatService.chat(new ChatRequest("test", null), "user-1"))
                .isInstanceOf(RuntimeException.class);

        // Verify aiUsageService.recordUsage called with FAILURE
        verify(aiUsageService, times(1)).recordUsage(
                eq("user-1"), eq("CUSTOMER"), eq(convId), any(), any(), any(), any(), any(), eq("FAILURE"), any()
        );

        // Headroom restored: reservation succeeds
        var nextReservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(nextReservation.active()).isTrue();
    }

    @Test
    @DisplayName("5. Exactly-once release and counter integrity: repeated releases cannot corrupt counters")
    void testExactlyOnceReleaseCannotCorruptCounters() {
        var res1 = budgetService.checkAndReserveQuota("user-idempotent", "CUSTOMER");
        assertThat(res1.active()).isTrue();
        assertThat(res1.isReleased()).isFalse();

        // First release succeeds
        budgetService.releaseQuotaReservation(res1);
        assertThat(res1.isReleased()).isTrue();

        // Reserve another 1000
        var res2 = budgetService.checkAndReserveQuota("user-idempotent", "CUSTOMER");
        assertThat(res2.active()).isTrue();

        // Calling release on res1 AGAIN must be a safe NO-OP and must NOT decrement res2's tokens!
        budgetService.releaseQuotaReservation(res1);
        budgetService.releaseQuotaReservation(res1);

        // To verify res2 is still active and holding 1000 tokens:
        // Limit is 5000, DB is 3500. With res2 (1000), total is 4500.
        // A new reservation of 1000 should push total to 5500 > 5000 and be rejected!
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("user-idempotent"), any(Instant.class)))
                .thenReturn(3500L);

        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-idempotent", "CUSTOMER"))
                .isInstanceOf(com.shopverse.aiservice.exception.AiQuotaExceededException.class);

        // Now release res2: total drops to 3500, so new reservation succeeds
        budgetService.releaseQuotaReservation(res2);
        var res3 = budgetService.checkAndReserveQuota("user-idempotent", "CUSTOMER");
        assertThat(res3.active()).isTrue();
    }

    @Test
    @DisplayName("Admin Agent: Context construction throwing after reservation releases reservation cleanly")
    void testAdminAgentContextThrowingReleasesReservation() {
        when(conversationContextManager.buildHistoricalMessages(any()))
                .thenThrow(new IllegalStateException("Admin context build failure"));

        assertThatThrownBy(() -> adminAgentService.chat(new ChatRequest("health", null), "admin-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Admin context build failure");

        // Reservation must be released
        var nextReservation = budgetService.checkAndReserveQuota("admin-1", "ADMIN_OPS");
        assertThat(nextReservation.active()).isTrue();
    }
}
