package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ConversationMessageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages conversation history context sizing, role mapping, character budgets,
 * and Spring AI message conversion for Google Gemini multi-turn execution.
 */
@Component
public class ConversationContextManager {

    private static final Logger log = LoggerFactory.getLogger(ConversationContextManager.class);

    private final int maxMessages;
    private final int maxTotalChars;
    private final int maxMessageChars;

    public ConversationContextManager(
            @Value("${shopverse.ai.history.max-messages:10}") int maxMessages,
            @Value("${shopverse.ai.history.max-total-chars:12000}") int maxTotalChars,
            @Value("${shopverse.ai.history.max-message-chars:3000}") int maxMessageChars) {
        this.maxMessages = Math.max(1, maxMessages);
        this.maxTotalChars = Math.max(10, maxTotalChars);
        this.maxMessageChars = Math.max(10, maxMessageChars);
    }

    /**
     * Filters, truncates, and bounds raw conversation history into a list of Spring AI Messages.
     * Guarantees strict adherence to message count and character budgets while maintaining
     * chronological order (oldest to newest).
     *
     * @param history Raw chronological list of historical conversation messages.
     * @return Bounded list of Spring AI Message instances (UserMessage and AssistantMessage).
     */
    public List<Message> buildHistoricalMessages(List<ConversationMessageDto> history) {
        if (history == null || history.isEmpty()) {
            return Collections.emptyList();
        }

        // 1. Cap message count to the most recent maxMessages (preserving chronological order)
        int startIndex = Math.max(0, history.size() - maxMessages);
        List<ConversationMessageDto> boundedList = new ArrayList<>(history.subList(startIndex, history.size()));

        // 2. Sanitize and bound individual message length
        List<ConversationMessageDto> sanitizedList = new ArrayList<>(boundedList.size());
        for (ConversationMessageDto msg : boundedList) {
            if (msg == null || msg.content() == null || msg.content().isBlank()) {
                continue;
            }
            String content = msg.content().trim();
            if (content.length() > maxMessageChars) {
                log.debug("Truncating historical message exceeding maximum allowed length of [{}] chars", maxMessageChars);
                content = content.substring(0, maxMessageChars - 3) + "...";
            }
            sanitizedList.add(new ConversationMessageDto(msg.role(), content, msg.createdAt()));
        }

        // 3. Enforce maximum total characters budget (drop oldest turns from front if budget exceeded)
        int totalChars = sanitizedList.stream().mapToInt(m -> m.content().length()).sum();
        while (totalChars > maxTotalChars && !sanitizedList.isEmpty()) {
            ConversationMessageDto removed = sanitizedList.remove(0);
            totalChars -= removed.content().length();
            log.debug("Evicted oldest historical message to adhere to total context character budget of [{}]", maxTotalChars);
        }

        // 4. Pair preservation: if oldest remaining message is an orphan assistant message, drop it if pair exists
        if (sanitizedList.size() > 1 && "assistant".equalsIgnoreCase(sanitizedList.get(0).role())) {
            sanitizedList.remove(0);
        }

        // 5. Convert to Spring AI domain Messages with explicit role mapping
        List<Message> springAiMessages = new ArrayList<>(sanitizedList.size());
        for (ConversationMessageDto dto : sanitizedList) {
            if ("assistant".equalsIgnoreCase(dto.role())) {
                springAiMessages.add(new AssistantMessage(dto.content()));
            } else {
                // Map "user" and any non-assistant roles safely to UserMessage.
                // NEVER treat history as SystemMessage to prevent prompt injection or overriding system instructions.
                springAiMessages.add(new UserMessage(dto.content()));
            }
        }

        return springAiMessages;
    }

    public int getMaxMessages() {
        return maxMessages;
    }

    public int getMaxTotalChars() {
        return maxTotalChars;
    }

    public int getMaxMessageChars() {
        return maxMessageChars;
    }
}
