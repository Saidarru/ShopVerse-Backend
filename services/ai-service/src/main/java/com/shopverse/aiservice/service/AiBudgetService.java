package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiBudgetProperties;
import com.shopverse.aiservice.exception.AiQuotaExceededException;
import com.shopverse.aiservice.repository.TokenUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Concurrency-safe AI Budget and Quota Service.
 *
 * Enforces:
 * 1. Per-user daily token and cost quotas (differentiated by CUSTOMER vs ADMIN_OPS).
 * 2. Platform-wide global daily token and cost budgets.
 * 3. Atomic budget reservation before external LLM calls to prevent concurrent race condition overruns.
 * 4. Deterministic reconciliation and release after call completion or failure.
 */
@Service
public class AiBudgetService {

    private static final Logger log = LoggerFactory.getLogger(AiBudgetService.class);

    private final AiBudgetProperties budgetProperties;
    private final TokenUsageRepository tokenUsageRepository;

    // In-memory atomic counters for current-day reservations to eliminate DB lock contention
    private final ConcurrentHashMap<String, AtomicLong> userReservedTokens = new ConcurrentHashMap<>();
    private final AtomicLong globalReservedTokens = new AtomicLong(0);

    public AiBudgetService(AiBudgetProperties budgetProperties, TokenUsageRepository tokenUsageRepository) {
        this.budgetProperties = budgetProperties != null ? budgetProperties : new AiBudgetProperties();
        this.tokenUsageRepository = tokenUsageRepository;
    }

    /**
     * Atomically validates and reserves estimated tokens for an impending AI turn.
     * Throws AiQuotaExceededException if any configured limit would be violated.
     */
    public QuotaReservation checkAndReserveQuota(String userId, String agentType) {
        if (!budgetProperties.isEnabled()) {
            return QuotaReservation.unrestricted(userId, agentType);
        }

        if (userId == null || userId.isBlank()) {
            userId = "anonymous";
        }
        boolean isAdmin = "ADMIN_OPS".equalsIgnoreCase(agentType);
        long tokenLimit = isAdmin
                ? (budgetProperties.getAdminDailyTokenLimit() != null ? budgetProperties.getAdminDailyTokenLimit() : Long.MAX_VALUE)
                : (budgetProperties.getCustomerDailyTokenLimit() != null ? budgetProperties.getCustomerDailyTokenLimit() : Long.MAX_VALUE);

        BigDecimal costLimit = isAdmin
                ? budgetProperties.getAdminDailyCostLimit()
                : budgetProperties.getCustomerDailyCostLimit();

        int estimatedTokens = budgetProperties.getEstimatedTurnTokens() > 0
                ? budgetProperties.getEstimatedTurnTokens()
                : 1500;

        Instant startOfDay = Instant.now().truncatedTo(ChronoUnit.DAYS);

        // 1. Check user cost limit if configured
        if (costLimit != null && tokenUsageRepository != null) {
            BigDecimal currentCost = tokenUsageRepository.sumCostByUserIdSince(userId, startOfDay);
            if (currentCost != null && currentCost.compareTo(costLimit) >= 0) {
                log.warn("AI daily cost quota exceeded for user [{}] ({}/{} USD)", userId, currentCost, costLimit);
                throw new AiQuotaExceededException(
                        "Daily AI usage cost limit exceeded for your account. Please try again tomorrow.",
                        "USER_COST_QUOTA_EXCEEDED"
                );
            }
        }

        // 2. Check global cost budget if configured
        if (budgetProperties.getGlobalDailyCostBudget() != null && tokenUsageRepository != null) {
            BigDecimal globalCost = tokenUsageRepository.sumGlobalCostSince(startOfDay);
            if (globalCost != null && globalCost.compareTo(budgetProperties.getGlobalDailyCostBudget()) >= 0) {
                log.error("Platform-wide daily AI cost budget reached ({}/{} USD)", globalCost, budgetProperties.getGlobalDailyCostBudget());
                throw new AiQuotaExceededException(
                        "ShopVerse AI is temporarily unavailable due to daily platform capacity limits.",
                        "GLOBAL_COST_BUDGET_EXCEEDED"
                );
            }
        }

        // 3. Concurrency-safe atomic token reservation per user
        AtomicLong userReservation = userReservedTokens.computeIfAbsent(userId, k -> new AtomicLong(0));
        long currentDbTokens = tokenUsageRepository != null ? tokenUsageRepository.sumTotalTokensByUserIdSince(userId, startOfDay) : 0;

        long newReserved = userReservation.addAndGet(estimatedTokens);
        if (currentDbTokens + newReserved > tokenLimit) {
            // Revert reservation
            userReservation.addAndGet(-estimatedTokens);
            log.warn("AI daily token quota exceeded for user [{}] (used: {}, reserved: {}, limit: {})",
                    userId, currentDbTokens, newReserved, tokenLimit);
            throw new AiQuotaExceededException(
                    "Daily AI token quota exceeded for your account. Please try again tomorrow.",
                    "USER_TOKEN_QUOTA_EXCEEDED"
            );
        }

        // 4. Concurrency-safe atomic global token budget reservation
        if (budgetProperties.getGlobalDailyTokenBudget() != null) {
            long globalDbTokens = tokenUsageRepository != null ? tokenUsageRepository.sumGlobalTotalTokensSince(startOfDay) : 0;
            long newGlobalReserved = globalReservedTokens.addAndGet(estimatedTokens);
            if (globalDbTokens + newGlobalReserved > budgetProperties.getGlobalDailyTokenBudget()) {
                // Revert both reservations
                globalReservedTokens.addAndGet(-estimatedTokens);
                userReservation.addAndGet(-estimatedTokens);
                log.error("Platform-wide daily AI token budget exceeded (used: {}, reserved: {}, budget: {})",
                        globalDbTokens, newGlobalReserved, budgetProperties.getGlobalDailyTokenBudget());
                throw new AiQuotaExceededException(
                        "ShopVerse AI is temporarily unavailable due to daily platform capacity limits.",
                        "GLOBAL_TOKEN_BUDGET_EXCEEDED"
                );
            }
        }

        return new QuotaReservation(UUID.randomUUID(), userId, agentType, estimatedTokens, true);
    }

    /**
     * Releases the active reservation after an AI turn completes (either successfully or exceptionally).
     * Thread-safe and strictly idempotent: repeated releases on the same reservation safely no-op.
     */
    public void releaseQuotaReservation(QuotaReservation reservation) {
        if (reservation == null || !reservation.markReleased()) {
            return;
        }

        AtomicLong userReservation = userReservedTokens.get(reservation.userId());
        if (userReservation != null) {
            userReservation.updateAndGet(current -> Math.max(0, current - reservation.reservedTokens()));
        }

        if (budgetProperties.getGlobalDailyTokenBudget() != null) {
            globalReservedTokens.updateAndGet(current -> Math.max(0, current - reservation.reservedTokens()));
        }
    }

    public static class QuotaReservation {
        private final UUID reservationId;
        private final String userId;
        private final String agentType;
        private final int reservedTokens;
        private final boolean active;
        private final java.util.concurrent.atomic.AtomicBoolean released = new java.util.concurrent.atomic.AtomicBoolean(false);

        public QuotaReservation(UUID reservationId, String userId, String agentType, int reservedTokens, boolean active) {
            this.reservationId = reservationId;
            this.userId = userId;
            this.agentType = agentType;
            this.reservedTokens = reservedTokens;
            this.active = active;
        }

        public static QuotaReservation unrestricted(String userId, String agentType) {
            return new QuotaReservation(UUID.randomUUID(), userId, agentType, 0, false);
        }

        public UUID reservationId() {
            return reservationId;
        }

        public String userId() {
            return userId;
        }

        public String agentType() {
            return agentType;
        }

        public int reservedTokens() {
            return reservedTokens;
        }

        public boolean active() {
            return active;
        }

        public boolean markReleased() {
            return active && released.compareAndSet(false, true);
        }

        public boolean isReleased() {
            return released.get();
        }
    }
}
