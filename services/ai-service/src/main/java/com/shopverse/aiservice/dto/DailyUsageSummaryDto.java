package com.shopverse.aiservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Aggregated administrative daily usage and estimated cost summary.
 */
public record DailyUsageSummaryDto(
        LocalDate date,
        long totalRequests,
        long totalTokens,
        long totalPromptTokens,
        long totalCompletionTokens,
        BigDecimal totalEstimatedCost,
        String currency,
        Map<String, AgentTypeUsageDto> byAgentType,
        Map<String, ModelUsageDto> byModel,
        Map<String, Long> requestOutcomes
) {
    public record AgentTypeUsageDto(
            String agentType,
            long requests,
            long promptTokens,
            long completionTokens,
            long totalTokens,
            BigDecimal estimatedCost
    ) {}

    public record ModelUsageDto(
            String provider,
            String model,
            long requests,
            long promptTokens,
            long completionTokens,
            long totalTokens,
            BigDecimal estimatedCost
    ) {}
}
