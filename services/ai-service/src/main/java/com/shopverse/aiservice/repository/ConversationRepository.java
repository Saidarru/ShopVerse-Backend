package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByIdAndUserId(UUID id, String userId);

    Optional<Conversation> findByIdAndUserIdAndAgentType(UUID id, String userId, AgentType agentType);

    List<Conversation> findByUserIdAndIsActiveTrueOrderByUpdatedAtDesc(String userId);

    List<Conversation> findByUserIdAndAgentTypeAndIsActiveTrueOrderByUpdatedAtDesc(String userId, AgentType agentType);
}
