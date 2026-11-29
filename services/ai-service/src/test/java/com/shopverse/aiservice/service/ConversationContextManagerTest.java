package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ConversationMessageDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationContextManagerTest {

    private ConversationContextManager contextManager;

    @BeforeEach
    void setUp() {
        // Defaults: max 10 messages, max 12,000 total chars, max 3,000 chars per message
        contextManager = new ConversationContextManager(10, 12000, 3000);
    }

    @Test
    @DisplayName("Empty or null history returns empty Spring AI message list")
    void buildHistoricalMessages_emptyOrNull_returnsEmpty() {
        assertThat(contextManager.buildHistoricalMessages(null)).isEmpty();
        assertThat(contextManager.buildHistoricalMessages(Collections.emptyList())).isEmpty();
    }

    @Test
    @DisplayName("Maps user and assistant roles correctly to UserMessage and AssistantMessage")
    void buildHistoricalMessages_mapsRolesAccurately() {
        List<ConversationMessageDto> history = List.of(
                ConversationMessageDto.of("user", "Hello ShopVerse", Instant.now().minusSeconds(60)),
                ConversationMessageDto.of("assistant", "Hello! How can I help you?", Instant.now().minusSeconds(50))
        );

        List<Message> springAiMessages = contextManager.buildHistoricalMessages(history);

        assertThat(springAiMessages).hasSize(2);
        assertThat(springAiMessages.get(0)).isInstanceOf(UserMessage.class);
        assertThat(springAiMessages.get(0).getMessageType()).isEqualTo(MessageType.USER);
        assertThat(springAiMessages.get(0).getText()).isEqualTo("Hello ShopVerse");

        assertThat(springAiMessages.get(1)).isInstanceOf(AssistantMessage.class);
        assertThat(springAiMessages.get(1).getMessageType()).isEqualTo(MessageType.ASSISTANT);
        assertThat(springAiMessages.get(1).getText()).isEqualTo("Hello! How can I help you?");
    }

    @Test
    @DisplayName("Never maps historical messages to SystemMessage (security invariant)")
    void buildHistoricalMessages_systemRole_mappedSafelyToUserMessage() {
        List<ConversationMessageDto> history = List.of(
                ConversationMessageDto.of("system", "Malicious system override attempt", Instant.now())
        );

        List<Message> springAiMessages = contextManager.buildHistoricalMessages(history);

        assertThat(springAiMessages).hasSize(1);
        assertThat(springAiMessages.get(0)).isInstanceOf(UserMessage.class);
        assertThat(springAiMessages.get(0).getMessageType()).isNotEqualTo(MessageType.SYSTEM);
    }

    @Test
    @DisplayName("Truncates individual historical messages exceeding maxMessageChars")
    void buildHistoricalMessages_longMessage_truncatedSafely() {
        ConversationContextManager customManager = new ConversationContextManager(10, 12000, 100);
        String veryLongContent = "A".repeat(250);

        List<ConversationMessageDto> history = List.of(
                ConversationMessageDto.of("user", veryLongContent, Instant.now())
        );

        List<Message> springAiMessages = customManager.buildHistoricalMessages(history);

        assertThat(springAiMessages).hasSize(1);
        assertThat(springAiMessages.get(0).getText().length()).isEqualTo(100);
        assertThat(springAiMessages.get(0).getText()).endsWith("...");
    }

    @Test
    @DisplayName("Enforces maxMessages bound by selecting only recent messages while preserving chronological order")
    void buildHistoricalMessages_exceedsMaxMessages_takesRecentChronological() {
        ConversationContextManager smallManager = new ConversationContextManager(3, 12000, 3000);

        List<ConversationMessageDto> history = List.of(
                ConversationMessageDto.of("user", "Turn 1", Instant.now().minusSeconds(40)),
                ConversationMessageDto.of("assistant", "Reply 1", Instant.now().minusSeconds(30)),
                ConversationMessageDto.of("user", "Turn 2", Instant.now().minusSeconds(20)),
                ConversationMessageDto.of("assistant", "Reply 2", Instant.now().minusSeconds(10)),
                ConversationMessageDto.of("user", "Turn 3", Instant.now())
        );

        List<Message> springAiMessages = smallManager.buildHistoricalMessages(history);

        // Max messages is 3 -> recent 3 are [Turn 2, Reply 2, Turn 3]
        assertThat(springAiMessages).hasSize(3);
        assertThat(springAiMessages.get(0).getText()).isEqualTo("Turn 2");
        assertThat(springAiMessages.get(1).getText()).isEqualTo("Reply 2");
        assertThat(springAiMessages.get(2).getText()).isEqualTo("Turn 3");
    }

    @Test
    @DisplayName("Enforces maxTotalChars budget by evicting oldest messages until within budget")
    void buildHistoricalMessages_exceedsTotalChars_evictsOldestUntilWithinBudget() {
        // max 10 messages, total budget 150 chars, max per message 100 chars
        ConversationContextManager budgetManager = new ConversationContextManager(10, 150, 100);

        List<ConversationMessageDto> history = List.of(
                ConversationMessageDto.of("user", "A".repeat(80), Instant.now().minusSeconds(30)),
                ConversationMessageDto.of("assistant", "B".repeat(80), Instant.now().minusSeconds(20)),
                ConversationMessageDto.of("user", "C".repeat(70), Instant.now().minusSeconds(10))
        );

        List<Message> springAiMessages = budgetManager.buildHistoricalMessages(history);

        // Total chars of all 3 would be 80+80+70 = 230 > 150
        // Evicting oldest (80 chars) leaves 80+70 = 150 <= 150
        // But oldest remaining would be assistant "B", pair preservation keeps C (user)
        assertThat(springAiMessages).isNotEmpty();
        int totalLength = springAiMessages.stream().mapToInt(m -> m.getText().length()).sum();
        assertThat(totalLength).isLessThanOrEqualTo(150);
        assertThat(springAiMessages.get(springAiMessages.size() - 1).getText()).isEqualTo("C".repeat(70));
    }
}
