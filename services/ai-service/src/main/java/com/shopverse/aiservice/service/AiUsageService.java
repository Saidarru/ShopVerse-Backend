package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiBudgetProperties;
import com.shopverse.aiservice.dto.BudgetStatusDto;
import com.shopverse.aiservice.dto.DailyUsageSummaryDto;
import com.shopverse.aiservice.dto.UserUsageSummaryDto;
import com.shopverse.aiservice.model.TokenUsageRecord;
import com.shopverse.aiservice.repository.TokenUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Service managing AI token usage persistence, cost calculation, and aggregation reporting.
 */
@Service
public class AiUsageService {

    private static final Logger log = LoggerFactory.getLogger(AiUsageService.class);

    private final TokenUsageRepository tokenUsageRepository;
    private final AiCostCalculationService costCalculationService;
    private final AiBudgetService budgetService;
    private final AiBudgetProperties budgetProperties;

    public AiUsageService(
            TokenUsageRepository tokenUsageRepository,
            AiCostCalculationService costCalculationService,
            AiBudgetService budgetService,
            AiBudgetProperties budgetProperties) {
        this.tokenUsageRepository = tokenUsageRepository;
        this.costCalculationService = costCalculationService;
        this.budgetService = budgetService;
        this.budgetProperties = budgetProperties != null ? budgetProperties : new AiBudgetProperties();
    }

    /**
     * Persists token usage in a short, dedicated transaction and reconciles budget reservation.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public TokenUsageRecord recordUsage(
            String userId,
            String agentType,
            UUID conversationId,
            String provider,
            String model,
            Integer promptTokens,
            Integer completionTokens,
            Integer totalTokens,
            String outcome,
            AiBudgetService.QuotaReservation reservation) {

        try {
            String safeUser = (userId != null && !userId.isBlank()) ? userId : "anonymous";
            String safeAgent = (agentType != null && !agentType.isBlank()) ? agentType : "CUSTOMER";
            String safeProvider = (provider != null && !provider.isBlank()) ? provider : "gemini";
            String safeModel = (model != null && !model.isBlank()) ? model : "gemini-2.5-flash";
            String safeOutcome = (outcome != null && !outcome.isBlank()) ? outcome : "SUCCESS";

            AiCostCalculationService.CostCalculationResult costResult =
                    costCalculationService.calculateCost(safeModel, promptTokens, completionTokens);

            TokenUsageRecord record = new TokenUsageRecord(
                    safeUser,
                    safeAgent,
                    conversationId,
                    safeProvider,
                    safeModel,
                    promptTokens,
                    completionTokens,
                    totalTokens,
                    costResult.estimatedCost(),
                    costResult.currency(),
                    costResult.pricingStatus(),
                    safeOutcome
            );

            TokenUsageRecord saved = tokenUsageRepository.save(record);
            log.debug("Recorded AI token usage for user [{}] model [{}]: {} prompt, {} completion, {} total, cost: {} {}",
                    safeUser, safeModel, promptTokens, completionTokens, totalTokens,
                    costResult.estimatedCost(), costResult.currency());
            return saved;
        } finally {
            if (reservation != null && budgetService != null) {
                budgetService.releaseQuotaReservation(reservation);
            }
        }
    }

    /**
     * Retrieves aggregated administrative daily summary.
     */
    @Transactional(readOnly = true)
    public DailyUsageSummaryDto getDailySummary(LocalDate date) {
        LocalDate queryDate = date != null ? date : LocalDate.now(ZoneOffset.UTC);
        Instant startOfDay = queryDate.atStartOfDay().toInstant(ZoneOffset.UTC);

        long totalRequests = tokenUsageRepository.countGlobalRequestsSince(startOfDay);
        long totalTokens = tokenUsageRepository.sumGlobalTotalTokensSince(startOfDay);
        BigDecimal totalCost = tokenUsageRepository.sumGlobalCostSince(startOfDay);

        long promptTokensSum = 0;
        long completionTokensSum = 0;

        // Breakdown by Agent Type
        Map<String, DailyUsageSummaryDto.AgentTypeUsageDto> byAgent = new LinkedHashMap<>();
        List<Object[]> agentRows = tokenUsageRepository.aggregateByAgentTypeSince(startOfDay);
        for (Object[] row : agentRows) {
            String agentType = (String) row[0];
            long pTokens = ((Number) row[1]).longValue();
            long cTokens = ((Number) row[2]).longValue();
            long tTokens = ((Number) row[3]).longValue();
            BigDecimal cost = (BigDecimal) row[4];
            long count = ((Number) row[5]).longValue();

            promptTokensSum += pTokens;
            completionTokensSum += cTokens;

            byAgent.put(agentType, new DailyUsageSummaryDto.AgentTypeUsageDto(
                    agentType, count, pTokens, cTokens, tTokens, cost
            ));
        }

        // Breakdown by Provider and Model
        Map<String, DailyUsageSummaryDto.ModelUsageDto> byModel = new LinkedHashMap<>();
        List<Object[]> modelRows = tokenUsageRepository.aggregateByModelSince(startOfDay);
        for (Object[] row : modelRows) {
            String provider = (String) row[0];
            String model = (String) row[1];
            long pTokens = ((Number) row[2]).longValue();
            long cTokens = ((Number) row[3]).longValue();
            long tTokens = ((Number) row[4]).longValue();
            BigDecimal cost = (BigDecimal) row[5];
            long count = ((Number) row[6]).longValue();

            byModel.put(provider + "/" + model, new DailyUsageSummaryDto.ModelUsageDto(
                    provider, model, count, pTokens, cTokens, tTokens, cost
            ));
        }

        // Breakdown by Request Outcomes
        Map<String, Long> outcomes = new LinkedHashMap<>();
        List<Object[]> outcomeRows = tokenUsageRepository.aggregateByOutcomeSince(startOfDay);
        for (Object[] row : outcomeRows) {
            String outcome = (String) row[0];
            long count = ((Number) row[1]).longValue();
            outcomes.put(outcome, count);
        }

        return new DailyUsageSummaryDto(
                queryDate,
                totalRequests,
                totalTokens,
                promptTokensSum,
                completionTokensSum,
                totalCost,
                "USD",
                byAgent,
                byModel,
                outcomes
        );
    }

    /**
     * Retrieves sanitized per-user summary for the authenticated customer.
     */
    @Transactional(readOnly = true)
    public UserUsageSummaryDto getUserDailySummary(String userId, LocalDate date) {
        LocalDate queryDate = date != null ? date : LocalDate.now(ZoneOffset.UTC);
        Instant startOfDay = queryDate.atStartOfDay().toInstant(ZoneOffset.UTC);

        long totalRequests = tokenUsageRepository.countRequestsByUserIdSince(userId, startOfDay);
        long totalTokens = tokenUsageRepository.sumTotalTokensByUserIdSince(userId, startOfDay);

        Long limit = budgetProperties.getCustomerDailyTokenLimit();
        long remaining = limit != null ? Math.max(0, limit - totalTokens) : -1L;

        return new UserUsageSummaryDto(userId, queryDate, totalRequests, totalTokens, remaining, limit);
    }

    /**
     * Retrieves administrative budget and headroom status.
     */
    @Transactional(readOnly = true)
    public BudgetStatusDto getBudgetStatus() {
        Instant startOfDay = Instant.now().truncatedTo(ChronoUnit.DAYS);
        long consumedTokens = tokenUsageRepository.sumGlobalTotalTokensSince(startOfDay);
        BigDecimal consumedCost = tokenUsageRepository.sumGlobalCostSince(startOfDay);

        return new BudgetStatusDto(
                budgetProperties.isEnabled(),
                budgetProperties.getCustomerDailyTokenLimit(),
                budgetProperties.getAdminDailyTokenLimit(),
                budgetProperties.getCustomerDailyCostLimit(),
                budgetProperties.getAdminDailyCostLimit(),
                budgetProperties.getGlobalDailyTokenBudget(),
                budgetProperties.getGlobalDailyCostBudget(),
                consumedTokens,
                consumedCost
        );
    }
}
