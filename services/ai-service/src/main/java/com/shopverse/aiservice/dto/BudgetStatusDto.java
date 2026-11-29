package com.shopverse.aiservice.dto;

import java.math.BigDecimal;

/**
 * Administrative platform budget headroom and limits status.
 */
public record BudgetStatusDto(
        boolean budgetEnforcementEnabled,
        Long customerDailyTokenLimit,
        Long adminDailyTokenLimit,
        BigDecimal customerDailyCostLimit,
        BigDecimal adminDailyCostLimit,
        Long globalDailyTokenBudget,
        BigDecimal globalDailyCostBudget,
        long consumedTokensToday,
        BigDecimal consumedCostToday
) {}
