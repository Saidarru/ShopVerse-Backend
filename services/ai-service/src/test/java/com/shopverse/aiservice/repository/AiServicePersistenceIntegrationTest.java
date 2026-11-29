package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.config.TestAiConfig;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.model.IngestedDocument;
import com.shopverse.aiservice.model.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
@Transactional
class AiServicePersistenceIntegrationTest {

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private IngestedDocumentRepository ingestedDocumentRepository;

    @Test
    @DisplayName("Should persist conversation and cascade messages to H2 via Flyway migration")
    void persistAndRetrieveConversationWithMessages() {
        String userId = "customer-persistence-1";
        Conversation conv = new Conversation(userId, "Product Assistance");

        Message msg1 = new Message(conv, "user", "What are the specs of iPhone 16?");
        Message msg2 = new Message(conv, "assistant", "The iPhone 16 features an A18 Bionic chip.");

        conv.addMessage(msg1);
        conv.addMessage(msg2);

        Conversation saved = conversationRepository.save(conv);
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.isActive()).isTrue();

        Optional<Conversation> fetched = conversationRepository.findByIdAndUserId(saved.getId(), userId);
        assertThat(fetched).isPresent();
        assertThat(fetched.get().getTitle()).isEqualTo("Product Assistance");
        assertThat(fetched.get().getMessages()).hasSize(2);

        List<Message> messages = messageRepository.findByConversationIdOrderByCreatedAtAsc(saved.getId());
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).getRole()).isEqualTo("user");
        assertThat(messages.get(0).getContent()).contains("iPhone 16");
        assertThat(messages.get(1).getRole()).isEqualTo("assistant");
        assertThat(messages.get(1).getContent()).contains("A18 Bionic");
    }

    @Test
    @DisplayName("Should return conversations ordered by updatedAt DESC for specific user")
    void findByUserIdOrderedByUpdatedAtDesc() {
        String userId = "multi-session-user";

        Conversation conv1 = new Conversation(userId, "Session 1");
        conversationRepository.saveAndFlush(conv1);

        Conversation conv2 = new Conversation(userId, "Session 2");
        conversationRepository.saveAndFlush(conv2);

        List<Conversation> list = conversationRepository.findByUserIdAndIsActiveTrueOrderByUpdatedAtDesc(userId);
        assertThat(list).hasSize(2);
        assertThat(list.get(0).getTitle()).isEqualTo("Session 2");
        assertThat(list.get(1).getTitle()).isEqualTo("Session 1");
    }

    @Test
    @DisplayName("Should enforce cascade delete when conversation is removed")
    void cascadeDeleteMessages() {
        Conversation conv = new Conversation("user-del", "To be deleted");
        conv.addMessage(new Message(conv, "user", "Delete me"));
        Conversation saved = conversationRepository.saveAndFlush(conv);
        UUID convId = saved.getId();

        assertThat(messageRepository.findByConversationIdOrderByCreatedAtAsc(convId)).hasSize(1);

        conversationRepository.delete(saved);
        conversationRepository.flush();

        assertThat(conversationRepository.findById(convId)).isEmpty();
        assertThat(messageRepository.findByConversationIdOrderByCreatedAtAsc(convId)).isEmpty();
    }

    @Test
    @DisplayName("Should persist and track ingested documents via Flyway V2 schema")
    void persistAndTrackIngestedDocument() {
        IngestedDocument doc = new IngestedDocument(
                DocumentSource.POLICY,
                "POLICY-WARRANTY",
                "ShopVerse Warranty Policy",
                "abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890"
        );
        doc.setChunkCount(3);
        doc.setStatus(DocumentStatus.COMPLETED);

        IngestedDocument saved = ingestedDocumentRepository.saveAndFlush(doc);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(DocumentStatus.COMPLETED);
        assertThat(saved.getChunkCount()).isEqualTo(3);

        Optional<IngestedDocument> found = ingestedDocumentRepository.findByDocumentSourceAndSourceIdentifier(
                DocumentSource.POLICY, "POLICY-WARRANTY"
        );
        assertThat(found).isPresent();
        assertThat(found.get().getTitle()).isEqualTo("ShopVerse Warranty Policy");
    }

    @Test
    @DisplayName("Phase 3: Should retrieve bounded messages in DESC order and support pagination")
    void findByConversationIdOrderByCreatedAtDesc_boundedPaging() {
        String userId = "history-user-1";
        Conversation conv = new Conversation(userId, "Multi-turn Chat");
        conv = conversationRepository.saveAndFlush(conv);

        Instant baseTime = Instant.now();
        // Add 5 messages with strictly increasing timestamps
        for (int i = 1; i <= 5; i++) {
            Message m = new Message(conv, i % 2 == 1 ? "user" : "assistant", "Turn " + i);
            m.setCreatedAt(baseTime.plusSeconds(i));
            messageRepository.save(m);
        }
        messageRepository.flush();

        // Bounded retrieval of top 3 recent messages
        List<Message> recent3 = messageRepository.findByConversationIdOrderByCreatedAtDesc(
                conv.getId(), PageRequest.of(0, 3));

        assertThat(recent3).hasSize(3);
        assertThat(recent3.get(0).getContent()).isEqualTo("Turn 5");
        assertThat(recent3.get(1).getContent()).isEqualTo("Turn 4");
        assertThat(recent3.get(2).getContent()).isEqualTo("Turn 3");
    }
}
