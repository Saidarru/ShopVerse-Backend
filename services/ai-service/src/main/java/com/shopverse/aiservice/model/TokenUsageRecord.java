package com.shopverse.aiservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity representing a persisted AI token usage record.
 * Stored independently from conversation messages to maintain GDPR/privacy compliance
 * and optimize usage analytics without loading large message bodies.
 */
@Entity
@Table(name = "ai_token_usage")
public class TokenUsageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "agent_type", nullable = false, length = 32)
    private String agentType;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "provider", nullable = false, length = 64)
    private String provider;

    @Column(name = "model", nullable = false, length = 128)
    private String model;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "total_tokens")
    private Integer totalTokens;

    @Column(name = "estimated_cost", precision = 12, scale = 6)
    private BigDecimal estimatedCost;

    @Column(name = "currency", nullable = false, length = 8)
    private String currency = "USD";

    @Column(name = "pricing_status", nullable = false, length = 32)
    private String pricingStatus = "CALCULATED";

    @Column(name = "request_outcome", nullable = false, length = 32)
    private String requestOutcome = "SUCCESS";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public TokenUsageRecord() {
    }

    public TokenUsageRecord(
            String userId,
            String agentType,
            UUID conversationId,
            String provider,
            String model,
            Integer promptTokens,
            Integer completionTokens,
            Integer totalTokens,
            BigDecimal estimatedCost,
            String currency,
            String pricingStatus,
            String requestOutcome) {
        this.userId = userId;
        this.agentType = agentType;
        this.conversationId = conversationId;
        this.provider = provider;
        this.model = model;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.totalTokens = totalTokens;
        this.estimatedCost = estimatedCost;
        this.currency = currency != null ? currency : "USD";
        this.pricingStatus = pricingStatus != null ? pricingStatus : "CALCULATED";
        this.requestOutcome = requestOutcome != null ? requestOutcome : "SUCCESS";
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.currency == null) {
            this.currency = "USD";
        }
        if (this.pricingStatus == null) {
            this.pricingStatus = "CALCULATED";
        }
        if (this.requestOutcome == null) {
            this.requestOutcome = "SUCCESS";
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getAgentType() {
        return agentType;
    }

    public void setAgentType(String agentType) {
        this.agentType = agentType;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public void setConversationId(UUID conversationId) {
        this.conversationId = conversationId;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public void setPromptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public void setCompletionTokens(Integer completionTokens) {
        this.completionTokens = completionTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Integer totalTokens) {
        this.totalTokens = totalTokens;
    }

    public BigDecimal getEstimatedCost() {
        return estimatedCost;
    }

    public void setEstimatedCost(BigDecimal estimatedCost) {
        this.estimatedCost = estimatedCost;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getPricingStatus() {
        return pricingStatus;
    }

    public void setPricingStatus(String pricingStatus) {
        this.pricingStatus = pricingStatus;
    }

    public String getRequestOutcome() {
        return requestOutcome;
    }

    public void setRequestOutcome(String requestOutcome) {
        this.requestOutcome = requestOutcome;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
