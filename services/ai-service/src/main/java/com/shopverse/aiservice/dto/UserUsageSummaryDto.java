package com.shopverse.aiservice.dto;

import java.time.LocalDate;

/**
 * Customer-facing individual usage summary.
 * Returns only the authenticated user's own token statistics, without exposing
 * internal financial cost, system-wide budgets, or other users' usage.
 */
public record UserUsageSummaryDto(
        String userId,
        LocalDate date,
        long totalRequests,
        long totalTokens,
        long remainingTokensToday,
        Long dailyTokenLimit
) {}
