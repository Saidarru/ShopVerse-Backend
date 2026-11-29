package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.CacheConfig;
import com.shopverse.aiservice.dto.ConversationMessageDto;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Message;
import com.shopverse.aiservice.repository.MessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Service managing conversation history retrieval from SQL Server and bounded
 * in-process Caffeine caching.
 *
 * Enforces composite cache key (conversationId + userId + agentType) to guarantee strict
 * multi-tenant user isolation and zero cross-agent/cross-user cache leakage.
 */
@Service
public class ConversationMemoryService {

    private static final Logger log = LoggerFactory.getLogger(ConversationMemoryService.class);

    private final MessageRepository messageRepository;
    private final CacheManager cacheManager;
    private final int maxHistoryMessages;

    public ConversationMemoryService(
            MessageRepository messageRepository,
            CacheManager cacheManager,
            @Value("${shopverse.ai.history.max-messages:10}") int maxHistoryMessages) {
        this.messageRepository = messageRepository;
        this.cacheManager = cacheManager;
        this.maxHistoryMessages = Math.max(1, maxHistoryMessages);
    }

    /**
     * Retrieves bounded conversation history for the customer assistant.
     */
    public List<ConversationMessageDto> getHistory(UUID conversationId, String userId) {
        return getHistory(conversationId, userId, AgentType.CUSTOMER);
    }

    /**
     * Retrieves bounded conversation history for the specified agent persona and user.
     * Checks in-process Caffeine cache first. On miss, loads from SQL Server,
     * reverses into chronological order (oldest to newest), and populates cache.
     *
     * @param conversationId UUID of the active conversation session.
     * @param userId Authenticated user ID (JWT subject).
     * @param agentType Specific Agent persona (CUSTOMER or ADMIN_OPS).
     * @return Chronological list of previous messages, or empty list if new or empty session.
     */
    public List<ConversationMessageDto> getHistory(UUID conversationId, String userId, AgentType agentType) {
        if (conversationId == null || userId == null || userId.isBlank()) {
            return Collections.emptyList();
        }

        AgentType resolvedAgentType = agentType != null ? agentType : AgentType.CUSTOMER;
        String cacheKey = buildCacheKey(conversationId, userId, resolvedAgentType);

        // 1. Attempt retrieval from Caffeine cache
        try {
            Cache cache = cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE);
            if (cache != null) {
                @SuppressWarnings("unchecked")
                List<ConversationMessageDto> cached = cache.get(cacheKey, List.class);
                if (cached != null) {
                    log.debug("Caffeine history cache hit for conversation [{}] user [{}] agent [{}] ({} messages)",
                            conversationId, userId, resolvedAgentType, cached.size());
                    return new ArrayList<>(cached);
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to read from conversation history cache for conversation [{}] user [{}] agent [{}]: {}. Falling back to SQL Server.",
                    conversationId, userId, resolvedAgentType, ex.getMessage());
        }

        // 2. Cache miss or error: Load bounded recent messages from SQL Server
        log.debug("Caffeine history cache miss for conversation [{}] user [{}] agent [{}]. Loading from SQL Server.",
                conversationId, userId, resolvedAgentType);
        List<ConversationMessageDto> chronologicalHistory = loadFromDatabase(conversationId);

        // 3. Populate Caffeine cache
        try {
            Cache cache = cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE);
            if (cache != null) {
                cache.put(cacheKey, chronologicalHistory);
            }
        } catch (Exception ex) {
            log.warn("Failed to update conversation history cache for conversation [{}] user [{}] agent [{}]: {}",
                    conversationId, userId, resolvedAgentType, ex.getMessage());
        }

        return chronologicalHistory;
    }

    /**
     * Invalidates customer history cache.
     */
    public void invalidateHistory(UUID conversationId, String userId) {
        invalidateHistory(conversationId, userId, AgentType.CUSTOMER);
    }

    /**
     * Invalidates the cached history for a conversation when new messages are added
     * or on eviction.
     *
     * @param conversationId UUID of the conversation.
     * @param userId Authenticated customer ID.
     * @param agentType Agent persona.
     */
    public void invalidateHistory(UUID conversationId, String userId, AgentType agentType) {
        if (conversationId == null || userId == null || userId.isBlank()) {
            return;
        }

        AgentType resolvedAgentType = agentType != null ? agentType : AgentType.CUSTOMER;
        try {
            Cache cache = cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE);
            if (cache != null) {
                cache.evict(buildCacheKey(conversationId, userId, resolvedAgentType));
                log.debug("Invalidated conversation history cache for conversation [{}] user [{}] agent [{}]",
                        conversationId, userId, resolvedAgentType);
            }
        } catch (Exception ex) {
            log.warn("Error invalidating conversation history cache for conversation [{}] user [{}] agent [{}]: {}",
                    conversationId, userId, resolvedAgentType, ex.getMessage());
        }
    }

    /**
     * Appends a newly persisted message to the customer cached history.
     */
    public void appendToCache(UUID conversationId, String userId, ConversationMessageDto message) {
        appendToCache(conversationId, userId, AgentType.CUSTOMER, message);
    }

    /**
     * Appends a newly persisted message to the cached history while respecting
     * the maximum message boundary.
     *
     * @param conversationId UUID of the conversation.
     * @param userId Authenticated user ID.
     * @param agentType Agent persona.
     * @param message The newly saved message DTO.
     */
    public void appendToCache(UUID conversationId, String userId, AgentType agentType, ConversationMessageDto message) {
        if (conversationId == null || userId == null || userId.isBlank() || message == null) {
            return;
        }

        AgentType resolvedAgentType = agentType != null ? agentType : AgentType.CUSTOMER;
        String cacheKey = buildCacheKey(conversationId, userId, resolvedAgentType);
        try {
            Cache cache = cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE);
            if (cache != null) {
                @SuppressWarnings("unchecked")
                List<ConversationMessageDto> current = cache.get(cacheKey, List.class);
                List<ConversationMessageDto> updated = current != null ? new ArrayList<>(current) : new ArrayList<>();
                updated.add(message);

                // Maintain bounded window size
                if (updated.size() > maxHistoryMessages) {
                    updated = updated.subList(updated.size() - maxHistoryMessages, updated.size());
                }
                cache.put(cacheKey, updated);
            }
        } catch (Exception ex) {
            log.warn("Failed to update cache on append for conversation [{}] user [{}] agent [{}], evicting key: {}",
                    conversationId, userId, resolvedAgentType, ex.getMessage());
            invalidateHistory(conversationId, userId, resolvedAgentType);
        }
    }

    private List<ConversationMessageDto> loadFromDatabase(UUID conversationId) {
        // Query newest messages up to maxHistoryMessages
        List<Message> recentDesc = messageRepository.findByConversationIdOrderByCreatedAtDesc(
                conversationId, PageRequest.of(0, maxHistoryMessages));

        if (recentDesc.isEmpty()) {
            return Collections.emptyList();
        }

        // Reverse to restore strict chronological order (oldest to newest)
        List<Message> chronological = new ArrayList<>(recentDesc);
        Collections.reverse(chronological);

        List<ConversationMessageDto> dtoList = new ArrayList<>(chronological.size());
        for (Message m : chronological) {
            dtoList.add(new ConversationMessageDto(m.getRole(), m.getContent(), m.getCreatedAt()));
        }
        return dtoList;
    }

    /**
     * Generates a composite cache key for customer agent.
     */
    public String buildCacheKey(UUID conversationId, String userId) {
        return buildCacheKey(conversationId, userId, AgentType.CUSTOMER);
    }

    /**
     * Generates a composite cache key incorporating conversation ID, user ID, and agent persona
     * to eliminate any possibility of cross-user or cross-agent cache collision or leakage.
     */
    public String buildCacheKey(UUID conversationId, String userId, AgentType agentType) {
        AgentType resolvedType = agentType != null ? agentType : AgentType.CUSTOMER;
        return conversationId.toString() + ":" + userId.trim() + ":" + resolvedType.name();
    }
}
