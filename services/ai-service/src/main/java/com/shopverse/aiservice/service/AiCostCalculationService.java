package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiPricingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Production AI Cost Calculation Service.
 *
 * Requirements:
 * - Calculates estimated financial cost for LLM turns using externalized pricing.
 * - Strict financial arithmetic with BigDecimal and RoundingMode.HALF_UP.
 * - Input (prompt) and output (completion) token rates are calculated separately.
 * - Unknown models return UNKNOWN status and null cost; never fabricates rates or reports zero cost for unknown models.
 * - Explicitly handles free models (e.g. mock/test) with FREE status and BigDecimal.ZERO.
 */
@Service
public class AiCostCalculationService {

    private static final Logger log = LoggerFactory.getLogger(AiCostCalculationService.class);
    private static final int COST_SCALE = 6;
    private static final int CALCULATION_SCALE = 10;

    public static final String STATUS_CALCULATED = "CALCULATED";
    public static final String STATUS_UNKNOWN = "UNKNOWN";
    public static final String STATUS_FREE = "FREE";

    private final AiPricingProperties pricingProperties;

    public AiCostCalculationService(AiPricingProperties pricingProperties) {
        this.pricingProperties = pricingProperties != null ? pricingProperties : new AiPricingProperties();
    }

    /**
     * Calculates the estimated cost for a token usage event.
     *
     * @param modelIdentifier the model name (e.g. "gemini-2.5-flash", "gpt-4o")
     * @param promptTokens    number of prompt/input tokens
     * @param completionTokens number of completion/output tokens
     * @return CostCalculationResult with estimated cost or UNKNOWN status
     */
    public CostCalculationResult calculateCost(String modelIdentifier, Integer promptTokens, Integer completionTokens) {
        String currency = pricingProperties.getCurrency() != null ? pricingProperties.getCurrency() : "USD";
        String version = pricingProperties.getVersion() != null ? pricingProperties.getVersion() : "default";

        if (modelIdentifier == null || modelIdentifier.isBlank()) {
            return new CostCalculationResult(null, currency, STATUS_UNKNOWN, version, null, null);
        }

        AiPricingProperties.ModelRate rate = findRate(modelIdentifier);
        if (rate == null) {
            log.debug("No pricing configured for model [{}]. Returning UNKNOWN cost status.", modelIdentifier);
            return new CostCalculationResult(null, currency, STATUS_UNKNOWN, version, null, null);
        }

        if (rate.isFree()) {
            return new CostCalculationResult(
                    BigDecimal.ZERO.setScale(COST_SCALE, RoundingMode.HALF_UP),
                    currency,
                    STATUS_FREE,
                    version,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO
            );
        }

        if (rate.getPromptRate() == null || rate.getCompletionRate() == null) {
            log.warn("Incomplete pricing rates for model [{}]. Returning UNKNOWN.", modelIdentifier);
            return new CostCalculationResult(null, currency, STATUS_UNKNOWN, version, rate.getPromptRate(), rate.getCompletionRate());
        }

        if (promptTokens == null && completionTokens == null) {
            return new CostCalculationResult(null, currency, STATUS_UNKNOWN, version, rate.getPromptRate(), rate.getCompletionRate());
        }

        BigDecimal rateUnit = pricingProperties.getRateUnit();
        if (rateUnit == null || rateUnit.compareTo(BigDecimal.ZERO) <= 0) {
            rateUnit = new BigDecimal("1000000");
        }

        BigDecimal promptCost = BigDecimal.ZERO;
        if (promptTokens != null && promptTokens > 0) {
            promptCost = BigDecimal.valueOf(promptTokens)
                    .multiply(rate.getPromptRate())
                    .divide(rateUnit, CALCULATION_SCALE, RoundingMode.HALF_UP);
        }

        BigDecimal completionCost = BigDecimal.ZERO;
        if (completionTokens != null && completionTokens > 0) {
            completionCost = BigDecimal.valueOf(completionTokens)
                    .multiply(rate.getCompletionRate())
                    .divide(rateUnit, CALCULATION_SCALE, RoundingMode.HALF_UP);
        }

        BigDecimal totalCost = promptCost.add(completionCost).setScale(COST_SCALE, RoundingMode.HALF_UP);

        return new CostCalculationResult(
                totalCost,
                currency,
                STATUS_CALCULATED,
                version,
                rate.getPromptRate(),
                rate.getCompletionRate()
        );
    }

    private AiPricingProperties.ModelRate findRate(String modelIdentifier) {
        if (pricingProperties.getModels() == null || pricingProperties.getModels().isEmpty()) {
            return null;
        }

        // Direct match
        AiPricingProperties.ModelRate direct = pricingProperties.getModels().get(modelIdentifier);
        if (direct != null) {
            return direct;
        }

        // Case-insensitive normalized match
        String normalized = modelIdentifier.toLowerCase(Locale.ROOT).trim();
        for (var entry : pricingProperties.getModels().entrySet()) {
            if (entry.getKey().equalsIgnoreCase(normalized)) {
                return entry.getValue();
            }
        }

        // Substring match for common model prefixes (e.g. "gemini-2.5-flash-001" -> "gemini-2.5-flash")
        for (var entry : pricingProperties.getModels().entrySet()) {
            if (normalized.startsWith(entry.getKey().toLowerCase(Locale.ROOT))) {
                return entry.getValue();
            }
        }

        return null;
    }

    public record CostCalculationResult(
            BigDecimal estimatedCost,
            String currency,
            String pricingStatus,
            String pricingVersion,
            BigDecimal promptRate,
            BigDecimal completionRate
    ) {}
}
