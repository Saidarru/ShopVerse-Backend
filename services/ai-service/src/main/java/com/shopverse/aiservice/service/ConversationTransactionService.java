package com.shopverse.aiservice.service;

import com.shopverse.aiservice.exception.ConversationNotFoundException;
import com.shopverse.aiservice.exception.UnauthorizedConversationAccessException;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.model.Message;
import com.shopverse.aiservice.repository.ConversationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Dedicated short-transaction service for conversation session and message persistence.
 * Isolates database operations into minimal, short-lived transactions so that long-running
 * external AI network calls (Gemini/OpenAI/Claude) execute completely outside database transactions.
 * Guarantees that user message turns are committed before LLM invocation, preventing message loss.
 * Records generation status (COMPLETED, FAILED, GUARDED), provider, model, and token accounting metadata.
 */
@Service
public class ConversationTransactionService {

    private static final Logger log = LoggerFactory.getLogger(ConversationTransactionService.class);

    private final ConversationRepository conversationRepository;

    public ConversationTransactionService(ConversationRepository conversationRepository) {
        this.conversationRepository = conversationRepository;
    }

    public record UserTurnResult(
            UUID conversationId,
            String userId,
            AgentType agentType,
            Instant userMessageCreatedAt,
            Conversation conversation
    ) {
        public UserTurnResult(UUID conversationId, String userId, AgentType agentType, Instant userMessageCreatedAt) {
            this(conversationId, userId, agentType, userMessageCreatedAt, null);
        }
    }

    public record GuardedTurnResult(
            UUID conversationId,
            Instant userMessageCreatedAt,
            Instant assistantMessageCreatedAt
    ) {}

    /**
     * Short transaction: Validates ownership/persona, records inbound user message turn,
     * and commits immediately, releasing the database connection before external AI calls.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public UserTurnResult initializeUserTurn(UUID conversationId, String userId, String messageText, AgentType expectedAgentType) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User identity is required to conduct an AI conversation session.");
        }

        Conversation conversation;
        if (conversationId != null) {
            conversation = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ConversationNotFoundException(conversationId));

            if (!userId.equals(conversation.getUserId())) {
                log.warn("Access violation: User [{}] attempted to access conversation [{}] owned by [{}]",
                        userId, conversationId, conversation.getUserId());
                throw new UnauthorizedConversationAccessException(conversationId);
            }

            if (conversation.getAgentType() != expectedAgentType) {
                log.warn("Agent persona violation: User [{}] attempted to access [{}] conversation [{}] via [{}] endpoint",
                        userId, conversation.getAgentType(), conversationId, expectedAgentType);
                throw new UnauthorizedConversationAccessException(conversationId);
            }

            if (!conversation.isActive()) {
                log.warn("Attempted to chat in archived conversation [{}] by user [{}]", conversationId, userId);
                throw new ConversationNotFoundException(conversationId);
            }

            if ((conversation.getMessages() == null || conversation.getMessages().isEmpty())
                    && (conversation.getTitle() == null || conversation.getTitle().isBlank() || "New Chat".equalsIgnoreCase(conversation.getTitle().trim()))) {
                conversation.setTitle(generateTitle(messageText));
            }
        } else {
            String title = generateTitle(messageText);
            conversation = new Conversation(userId, title, expectedAgentType);
        }

        Message userMessage = new Message(conversation, "user", messageText);
        conversation.addMessage(userMessage);
        Conversation saved = conversationRepository.save(conversation);
        if (saved != null) {
            conversation = saved;
        }

        return new UserTurnResult(conversation.getId(), userId, conversation.getAgentType(), userMessage.getCreatedAt(), conversation);
    }

    /**
     * Short transaction: Records outbound assistant reply with default COMPLETED status.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public Instant recordAssistantTurn(UUID conversationId, String assistantReply) {
        return recordAssistantTurn(conversationId, null, assistantReply, "COMPLETED", null, null, null, null, null);
    }

    /**
     * Short transaction: Records outbound assistant reply with fallback conversation reference for test/mock compatibility.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public Instant recordAssistantTurn(UUID conversationId, Conversation fallbackConversation, String assistantReply) {
        return recordAssistantTurn(conversationId, fallbackConversation, assistantReply, "COMPLETED", null, null, null, null, null);
    }

    /**
     * Short transaction: Records outbound assistant reply with explicit status, provider, model, and token usage metadata.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public Instant recordAssistantTurn(UUID conversationId, Conversation fallbackConversation, String assistantReply,
                                       String status, String provider, String model,
                                       Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        return recordAssistantTurn(conversationId, fallbackConversation, assistantReply, status, provider, model,
                promptTokens, completionTokens, totalTokens, null);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Instant recordAssistantTurn(UUID conversationId, Conversation fallbackConversation, String assistantReply,
                                       String status, String provider, String model,
                                       Integer promptTokens, Integer completionTokens, Integer totalTokens,
                                       String metadata) {
        Conversation conversation = null;
        if (conversationId != null) {
            conversation = conversationRepository.findById(conversationId).orElse(null);
        }
        if (conversation == null) {
            conversation = fallbackConversation;
        }
        if (conversation == null) {
            throw new ConversationNotFoundException(conversationId);
        }

        Message assistantMessage = new Message(conversation, "assistant", assistantReply,
                status != null ? status : "COMPLETED", provider, model, promptTokens, completionTokens, totalTokens, metadata);
        conversation.addMessage(assistantMessage);
        Conversation saved = conversationRepository.save(conversation);
        if (saved != null) {
            conversation = saved;
        }

        return assistantMessage.getCreatedAt();
    }

    /**
     * Short transaction: Records both user turn and immediate refusal/guardrail reply when intercepted.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public GuardedTurnResult recordGuardedTurn(UUID conversationId, String userId, String userMessageText,
                                              String guardrailReply, AgentType expectedAgentType) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User identity is required to conduct an AI conversation session.");
        }

        Conversation conversation;
        if (conversationId != null) {
            conversation = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ConversationNotFoundException(conversationId));

            if (!userId.equals(conversation.getUserId())) {
                log.warn("Access violation: User [{}] attempted to access conversation [{}] owned by [{}]",
                        userId, conversationId, conversation.getUserId());
                throw new UnauthorizedConversationAccessException(conversationId);
            }

            if (conversation.getAgentType() != expectedAgentType) {
                log.warn("Agent persona violation: User [{}] attempted to access [{}] conversation [{}] via [{}] endpoint",
                        userId, conversation.getAgentType(), conversationId, expectedAgentType);
                throw new UnauthorizedConversationAccessException(conversationId);
            }

            if (!conversation.isActive()) {
                log.warn("Attempted to chat in archived conversation [{}] by user [{}]", conversationId, userId);
                throw new ConversationNotFoundException(conversationId);
            }

            if ((conversation.getMessages() == null || conversation.getMessages().isEmpty())
                    && (conversation.getTitle() == null || conversation.getTitle().isBlank() || "New Chat".equalsIgnoreCase(conversation.getTitle().trim()))) {
                conversation.setTitle(generateTitle(userMessageText));
            }
        } else {
            String title = generateTitle(userMessageText);
            conversation = new Conversation(userId, title, expectedAgentType);
        }

        Message userMessage = new Message(conversation, "user", userMessageText);
        conversation.addMessage(userMessage);
        Message assistantMessage = new Message(conversation, "assistant", guardrailReply,
                "GUARDED", "system-guardrail", null, null, null, null);
        conversation.addMessage(assistantMessage);
        Conversation saved = conversationRepository.save(conversation);
        if (saved != null) {
            conversation = saved;
        }

        return new GuardedTurnResult(conversation.getId(), userMessage.getCreatedAt(), assistantMessage.getCreatedAt());
    }

    private String generateTitle(String message) {
        String trimmed = message.trim();
        if (trimmed.length() <= 50) {
            return trimmed;
        }
        return trimmed.substring(0, 47) + "...";
    }
}
