package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.config.TestAiConfig;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.model.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
@Transactional
class ConversationAgentTypeIntegrationTest {

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Test
    @DisplayName("Should persist and partition conversations by AgentType (CUSTOMER vs ADMIN_OPS)")
    void persistAndPartitionByAgentType() {
        String adminUser = "admin-sys-1";

        Conversation customerConv = new Conversation(adminUser, "Customer shopping inquiry", AgentType.CUSTOMER);
        customerConv.addMessage(new Message(customerConv, "user", "Looking for wireless headphones"));
        Conversation savedCustomer = conversationRepository.save(customerConv);

        Conversation adminConv = new Conversation(adminUser, "Diagnose microservices", AgentType.ADMIN_OPS);
        adminConv.addMessage(new Message(adminConv, "user", "Check payment-service latency metrics"));
        Conversation savedAdmin = conversationRepository.save(adminConv);

        assertThat(savedCustomer.getAgentType()).isEqualTo(AgentType.CUSTOMER);
        assertThat(savedAdmin.getAgentType()).isEqualTo(AgentType.ADMIN_OPS);

        // Verify findByIdAndUserIdAndAgentType
        Optional<Conversation> customerFetch = conversationRepository.findByIdAndUserIdAndAgentType(
                savedCustomer.getId(), adminUser, AgentType.CUSTOMER);
        assertThat(customerFetch).isPresent();
        assertThat(customerFetch.get().getTitle()).isEqualTo("Customer shopping inquiry");

        // Attempting to query customer conversation as ADMIN_OPS returns empty
        Optional<Conversation> crossFetch = conversationRepository.findByIdAndUserIdAndAgentType(
                savedCustomer.getId(), adminUser, AgentType.ADMIN_OPS);
        assertThat(crossFetch).isEmpty();

        // Querying admin conversation as ADMIN_OPS succeeds
        Optional<Conversation> adminFetch = conversationRepository.findByIdAndUserIdAndAgentType(
                savedAdmin.getId(), adminUser, AgentType.ADMIN_OPS);
        assertThat(adminFetch).isPresent();
        assertThat(adminFetch.get().getTitle()).isEqualTo("Diagnose microservices");

        // Verify segregated list queries
        List<Conversation> customerList = conversationRepository.findByUserIdAndAgentTypeAndIsActiveTrueOrderByUpdatedAtDesc(
                adminUser, AgentType.CUSTOMER);
        assertThat(customerList).extracting(Conversation::getAgentType).containsOnly(AgentType.CUSTOMER);

        List<Conversation> adminList = conversationRepository.findByUserIdAndAgentTypeAndIsActiveTrueOrderByUpdatedAtDesc(
                adminUser, AgentType.ADMIN_OPS);
        assertThat(adminList).extracting(Conversation::getAgentType).containsOnly(AgentType.ADMIN_OPS);
    }
}
