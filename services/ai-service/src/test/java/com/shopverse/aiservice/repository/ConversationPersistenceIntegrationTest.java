package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.config.TestAiConfig;
import com.shopverse.aiservice.dto.ConversationMessageDto;
import com.shopverse.aiservice.exception.UnauthorizedConversationAccessException;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.model.Message;
import com.shopverse.aiservice.service.ConversationMemoryService;
import com.shopverse.aiservice.service.ConversationTransactionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verification test suite for Phase 7.3 Batch 7.3.4:
 * SQL Server / H2 Conversation and Message Persistence, Generation Status,
 * Token Accounting Metadata, Provider/Model Tracking, and Safe Recovery on Provider Failure.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
@Transactional
class ConversationPersistenceIntegrationTest {

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private ConversationTransactionService transactionService;

    @Autowired
    private ConversationMemoryService memoryService;

    @Autowired
    private CacheManager cacheManager;

    @Test
    @DisplayName("User message turn must be committed to database before LLM invocation")
    void initializeUserTurn_persistsUserMessageBeforeLlm() {
        String userId = "cust-persist-100";
        String messageText = "Can you help me find running shoes under $120?";

        ConversationTransactionService.UserTurnResult userTurn =
                transactionService.initializeUserTurn(null, userId, messageText, AgentType.CUSTOMER);

        assertThat(userTurn.conversationId()).isNotNull();
        assertThat(userTurn.userId()).isEqualTo(userId);
        assertThat(userTurn.agentType()).isEqualTo(AgentType.CUSTOMER);

        // Verify message is durable in SQL/H2 database
        List<Message> persistedMessages = messageRepository.findByConversationIdOrderByCreatedAtAsc(userTurn.conversationId());
        assertThat(persistedMessages).hasSize(1);
        Message userMsg = persistedMessages.get(0);
        assertThat(userMsg.getRole()).isEqualTo("user");
        assertThat(userMsg.getContent()).isEqualTo(messageText);
        assertThat(userMsg.getStatus()).isEqualTo("COMPLETED");
        assertThat(userMsg.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("Assistant turn must persist generation status COMPLETED, provider, model, and token counts")
    void recordAssistantTurn_persistsCompleteMetadataAndStatus() {
        String userId = "cust-persist-200";
        String userQuery = "Recommend wireless noise-cancelling headphones";
        ConversationTransactionService.UserTurnResult userTurn =
                transactionService.initializeUserTurn(null, userId, userQuery, AgentType.CUSTOMER);
        UUID conversationId = userTurn.conversationId();

        String assistantReply = "I recommend the Sony WH-1000XM5 and Bose QuietComfort 45.";
        transactionService.recordAssistantTurn(
                conversationId, null, assistantReply,
                "COMPLETED", "gemini", "gemini-3.5-flash-lite", 85, 42, 127
        );

        List<Message> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        assertThat(messages).hasSize(2);

        Message assistantMsg = messages.get(1);
        assertThat(assistantMsg.getRole()).isEqualTo("assistant");
        assertThat(assistantMsg.getContent()).isEqualTo(assistantReply);
        assertThat(assistantMsg.getStatus()).isEqualTo("COMPLETED");
        assertThat(assistantMsg.getProvider()).isEqualTo("gemini");
        assertThat(assistantMsg.getModel()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(assistantMsg.getPromptTokens()).isEqualTo(85);
        assertThat(assistantMsg.getCompletionTokens()).isEqualTo(42);
        assertThat(assistantMsg.getTotalTokens()).isEqualTo(127);
    }

    @Test
    @DisplayName("Provider failure must preserve user turn and record assistant turn with status FAILED")
    void providerFailure_preservesUserTurnAndRecordsFailedStatus() {
        String userId = "cust-persist-300";
        String userQuery = "What is the warranty policy on refurbished items?";
        ConversationTransactionService.UserTurnResult userTurn =
                transactionService.initializeUserTurn(null, userId, userQuery, AgentType.CUSTOMER);
        UUID conversationId = userTurn.conversationId();

        // Simulate provider failure during LLM invocation
        String fallbackErrorReply = "AI service usage limit has been reached. Please try again after the quota resets.";
        transactionService.recordAssistantTurn(
                conversationId, null, fallbackErrorReply,
                "FAILED", "gemini", "gemini-3.5-flash-lite", null, null, null
        );

        List<Message> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        assertThat(messages).hasSize(2);

        // Turn 1: User query preserved completely
        Message turn1 = messages.get(0);
        assertThat(turn1.getRole()).isEqualTo("user");
        assertThat(turn1.getContent()).isEqualTo(userQuery);

        // Turn 2: Safe error turn recorded with status FAILED
        Message turn2 = messages.get(1);
        assertThat(turn2.getRole()).isEqualTo("assistant");
        assertThat(turn2.getContent()).isEqualTo(fallbackErrorReply);
        assertThat(turn2.getStatus()).isEqualTo("FAILED");
        assertThat(turn2.getProvider()).isEqualTo("gemini");
        assertThat(turn2.getModel()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(turn2.getPromptTokens()).isNull();
    }

    @Test
    @DisplayName("History retrieval on cache miss/restart should restore chronological order from SQL database")
    void historyRetrieval_onCacheMiss_restoresChronologicalHistoryFromDatabase() {
        String userId = "cust-persist-400";
        ConversationTransactionService.UserTurnResult userTurn =
                transactionService.initializeUserTurn(null, userId, "Turn 1: Hi", AgentType.CUSTOMER);
        UUID convId = userTurn.conversationId();
        transactionService.recordAssistantTurn(convId, "Turn 1: Hello!");

        transactionService.initializeUserTurn(convId, userId, "Turn 2: What is your name?", AgentType.CUSTOMER);
        transactionService.recordAssistantTurn(convId, "Turn 2: I am ShopVerse AI.");

        // Clear in-process Caffeine cache to simulate service restart or memory eviction
        memoryService.invalidateHistory(convId, userId);

        // Retrieve from database via memoryService
        List<ConversationMessageDto> history = memoryService.getHistory(convId, userId);

        assertThat(history).hasSize(4);
        assertThat(history.get(0).role()).isEqualTo("user");
        assertThat(history.get(0).content()).isEqualTo("Turn 1: Hi");
        assertThat(history.get(1).role()).isEqualTo("assistant");
        assertThat(history.get(1).content()).isEqualTo("Turn 1: Hello!");
        assertThat(history.get(2).role()).isEqualTo("user");
        assertThat(history.get(2).content()).isEqualTo("Turn 2: What is your name?");
        assertThat(history.get(3).role()).isEqualTo("assistant");
        assertThat(history.get(3).content()).isEqualTo("Turn 2: I am ShopVerse AI.");
    }

    @Test
    @DisplayName("Customer isolation: User A cannot access or append to User B's conversation in SQL")
    void customerIsolation_preventsCrossUserConversationTampering() {
        String userA = "customer-alice";
        String userB = "customer-bob";

        ConversationTransactionService.UserTurnResult aliceTurn =
                transactionService.initializeUserTurn(null, userA, "Alice private shopping cart query", AgentType.CUSTOMER);
        UUID aliceConvId = aliceTurn.conversationId();

        // Bob attempts to initialize a turn on Alice's conversation
        assertThatThrownBy(() ->
                transactionService.initializeUserTurn(aliceConvId, userB, "Bob trying to hijack Alice session", AgentType.CUSTOMER))
                .isInstanceOf(UnauthorizedConversationAccessException.class);
    }

    @Test
    @DisplayName("Admin operations session must persist with AgentType ADMIN_OPS")
    void adminSession_persistsWithAdminOpsAgentType() {
        String adminId = "admin-sre-99";
        String adminQuery = "Check database latency and Hikari connection pool health";

        ConversationTransactionService.UserTurnResult adminTurn =
                transactionService.initializeUserTurn(null, adminId, adminQuery, AgentType.ADMIN_OPS);
        UUID convId = adminTurn.conversationId();

        transactionService.recordAssistantTurn(
                convId, null, "All Hikari pool metrics are nominal.",
                "COMPLETED", "gemini", "gemini-3.5-flash-lite", 110, 50, 160
        );

        Conversation conv = conversationRepository.findById(convId).orElseThrow();
        assertThat(conv.getAgentType()).isEqualTo(AgentType.ADMIN_OPS);
        assertThat(conv.getUserId()).isEqualTo(adminId);
    }
}
