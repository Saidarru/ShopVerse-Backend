package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.model.TokenUsageRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface TokenUsageRepository extends JpaRepository<TokenUsageRecord, UUID> {

    List<TokenUsageRecord> findByUserIdOrderByCreatedAtDesc(String userId);

    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM TokenUsageRecord u WHERE u.userId = :userId AND u.createdAt >= :since")
    long sumTotalTokensByUserIdSince(@Param("userId") String userId, @Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(u.estimatedCost), 0) FROM TokenUsageRecord u WHERE u.userId = :userId AND u.createdAt >= :since")
    BigDecimal sumCostByUserIdSince(@Param("userId") String userId, @Param("since") Instant since);

    @Query("SELECT COUNT(u) FROM TokenUsageRecord u WHERE u.userId = :userId AND u.createdAt >= :since")
    long countRequestsByUserIdSince(@Param("userId") String userId, @Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(u.totalTokens), 0) FROM TokenUsageRecord u WHERE u.createdAt >= :since")
    long sumGlobalTotalTokensSince(@Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(u.estimatedCost), 0) FROM TokenUsageRecord u WHERE u.createdAt >= :since")
    BigDecimal sumGlobalCostSince(@Param("since") Instant since);

    @Query("SELECT COUNT(u) FROM TokenUsageRecord u WHERE u.createdAt >= :since")
    long countGlobalRequestsSince(@Param("since") Instant since);

    @Query("SELECT u.agentType, COALESCE(SUM(u.promptTokens), 0), COALESCE(SUM(u.completionTokens), 0), " +
           "COALESCE(SUM(u.totalTokens), 0), COALESCE(SUM(u.estimatedCost), 0), COUNT(u) " +
           "FROM TokenUsageRecord u WHERE u.createdAt >= :since GROUP BY u.agentType")
    List<Object[]> aggregateByAgentTypeSince(@Param("since") Instant since);

    @Query("SELECT u.provider, u.model, COALESCE(SUM(u.promptTokens), 0), COALESCE(SUM(u.completionTokens), 0), " +
           "COALESCE(SUM(u.totalTokens), 0), COALESCE(SUM(u.estimatedCost), 0), COUNT(u) " +
           "FROM TokenUsageRecord u WHERE u.createdAt >= :since GROUP BY u.provider, u.model")
    List<Object[]> aggregateByModelSince(@Param("since") Instant since);

    @Query("SELECT u.requestOutcome, COUNT(u) FROM TokenUsageRecord u WHERE u.createdAt >= :since GROUP BY u.requestOutcome")
    List<Object[]> aggregateByOutcomeSince(@Param("since") Instant since);
}
