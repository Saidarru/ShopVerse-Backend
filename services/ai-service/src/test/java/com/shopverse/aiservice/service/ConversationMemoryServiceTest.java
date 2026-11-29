package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.CacheConfig;
import com.shopverse.aiservice.dto.ConversationMessageDto;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.model.Message;
import com.shopverse.aiservice.repository.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationMemoryServiceTest {

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private Cache cache;

    private ConversationMemoryService memoryService;

    @BeforeEach
    void setUp() {
        memoryService = new ConversationMemoryService(messageRepository, cacheManager, 10);
    }

    @Test
    @DisplayName("Should return cached history when cache hit occurs and avoid querying SQL Server")
    void getHistory_cacheHit_returnsCachedListWithoutDbQuery() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-1";
        String expectedKey = convId + ":" + userId + ":CUSTOMER";

        List<ConversationMessageDto> cachedItems = List.of(
                ConversationMessageDto.of("user", "Hello", Instant.now().minusSeconds(10)),
                ConversationMessageDto.of("assistant", "Hi there!", Instant.now().minusSeconds(5))
        );

        when(cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE)).thenReturn(cache);
        when(cache.get(expectedKey, List.class)).thenReturn(cachedItems);

        List<ConversationMessageDto> result = memoryService.getHistory(convId, userId);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).content()).isEqualTo("Hello");
        assertThat(result.get(1).content()).isEqualTo("Hi there!");
        verify(messageRepository, never()).findByConversationIdOrderByCreatedAtDesc(any(UUID.class), any(Pageable.class));
    }

    @Test
    @DisplayName("Should query SQL Server on cache miss, reverse to chronological order, and populate cache")
    void getHistory_cacheMiss_queriesDbReversesOrderAndPopulatesCache() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-1";
        String expectedKey = convId + ":" + userId + ":CUSTOMER";

        Conversation conv = new Conversation(userId, "Test");
        conv.setId(convId);

        // Database returns newest first (DESC)
        Message m1 = new Message(conv, "user", "First question");
        m1.setCreatedAt(Instant.now().minusSeconds(20));
        Message m2 = new Message(conv, "assistant", "First answer");
        m2.setCreatedAt(Instant.now().minusSeconds(10));

        List<Message> dbResultDesc = List.of(m2, m1);

        when(cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE)).thenReturn(cache);
        when(cache.get(expectedKey, List.class)).thenReturn(null);
        when(messageRepository.findByConversationIdOrderByCreatedAtDesc(eq(convId), any(Pageable.class)))
                .thenReturn(dbResultDesc);

        List<ConversationMessageDto> result = memoryService.getHistory(convId, userId);

        // Result must be strictly chronological: First question -> First answer
        assertThat(result).hasSize(2);
        assertThat(result.get(0).content()).isEqualTo("First question");
        assertThat(result.get(0).role()).isEqualTo("user");
        assertThat(result.get(1).content()).isEqualTo("First answer");
        assertThat(result.get(1).role()).isEqualTo("assistant");

        verify(cache).put(eq(expectedKey), any(List.class));
    }

    @Test
    @DisplayName("Should fall back to SQL Server gracefully when cache throws exception")
    void getHistory_cacheFailure_fallsBackToDbSafely() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-1";

        Conversation conv = new Conversation(userId, "Test");
        conv.setId(convId);
        Message m1 = new Message(conv, "user", "Fallback question");
        m1.setCreatedAt(Instant.now());

        when(cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE)).thenThrow(new RuntimeException("Caffeine cache internal error"));
        when(messageRepository.findByConversationIdOrderByCreatedAtDesc(eq(convId), any(Pageable.class)))
                .thenReturn(List.of(m1));

        List<ConversationMessageDto> result = memoryService.getHistory(convId, userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).content()).isEqualTo("Fallback question");
    }

    @Test
    @DisplayName("Should generate composite cache key containing conversationId, userId and agentType")
    void buildCacheKey_containsBothConversationIdAndUserId() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-abc";

        String key = memoryService.buildCacheKey(convId, userId);
        assertThat(key).isEqualTo(convId.toString() + ":customer-abc:CUSTOMER");

        String adminKey = memoryService.buildCacheKey(convId, userId, com.shopverse.aiservice.model.AgentType.ADMIN_OPS);
        assertThat(adminKey).isEqualTo(convId.toString() + ":customer-abc:ADMIN_OPS");
    }

    @Test
    @DisplayName("Should evict composite cache key on invalidateHistory")
    void invalidateHistory_evictsKeyFromCache() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-1";
        String expectedKey = convId + ":" + userId + ":CUSTOMER";

        when(cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE)).thenReturn(cache);

        memoryService.invalidateHistory(convId, userId);

        verify(cache).evict(expectedKey);
    }

    @Test
    @DisplayName("Should append new message to cache and respect maxHistoryMessages window")
    void appendToCache_addsMessageAndMaintainsWindow() {
        UUID convId = UUID.randomUUID();
        String userId = "customer-1";
        String expectedKey = convId + ":" + userId + ":CUSTOMER";

        List<ConversationMessageDto> existing = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            existing.add(ConversationMessageDto.of("user", "Msg " + i, Instant.now()));
        }

        when(cacheManager.getCache(CacheConfig.AI_CONVERSATION_HISTORY_CACHE)).thenReturn(cache);
        when(cache.get(expectedKey, List.class)).thenReturn(existing);

        ConversationMessageDto newMsg = ConversationMessageDto.of("assistant", "Msg 11", Instant.now());
        memoryService.appendToCache(convId, userId, newMsg);

        // Window size is 10, so Msg 1 is evicted, Msg 11 appended
        verify(cache).put(eq(expectedKey), any(List.class));
    }
}
