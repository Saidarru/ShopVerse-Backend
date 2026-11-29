package com.shopverse.aiservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Externalized configuration for AI model pricing registry.
 *
 * Requirements:
 * - Separate input (prompt) and output (completion) token rates.
 * - Rates expressed as Currency (default USD) per rateUnit tokens (default 1,000,000 tokens).
 * - All financial numbers handled with BigDecimal (scale 6+).
 * - Unknown models or missing prices must be handled safely without inventing rates.
 */
@Component
@ConfigurationProperties(prefix = "ai.pricing")
public class AiPricingProperties {

    /**
     * Standard currency code for pricing and billing (ISO 4217, e.g. USD).
     */
    private String currency = "USD";

    /**
     * Number of tokens per rate price. Industry standard is 1,000,000 tokens (1 MTok).
     */
    private BigDecimal rateUnit = new BigDecimal("1000000");

    /**
     * Version tag for current pricing table (for historical auditability).
     */
    private String version = "2026-Q4";

    /**
     * Model pricing map keyed by canonical or normalized model identifier.
     * Example keys: "gemini-2.5-flash", "gemini-1.5-pro", "gpt-4o", "mock".
     */
    private Map<String, ModelRate> models = new HashMap<>();

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getRateUnit() {
        return rateUnit;
    }

    public void setRateUnit(BigDecimal rateUnit) {
        this.rateUnit = rateUnit;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Map<String, ModelRate> getModels() {
        return models;
    }

    public void setModels(Map<String, ModelRate> models) {
        this.models = models;
        validate();
    }

    @jakarta.annotation.PostConstruct
    public void validate() {
        if (rateUnit != null && rateUnit.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("ai.pricing.rate-unit must be positive: " + rateUnit);
        }
        if (models != null) {
            for (Map.Entry<String, ModelRate> entry : models.entrySet()) {
                String modelName = entry.getKey();
                ModelRate rate = entry.getValue();
                if (rate != null) {
                    if (rate.getPromptRate() != null && rate.getPromptRate().compareTo(BigDecimal.ZERO) < 0) {
                        throw new IllegalArgumentException("Prompt rate for model [" + modelName + "] cannot be negative: " + rate.getPromptRate());
                    }
                    if (rate.getCompletionRate() != null && rate.getCompletionRate().compareTo(BigDecimal.ZERO) < 0) {
                        throw new IllegalArgumentException("Completion rate for model [" + modelName + "] cannot be negative: " + rate.getCompletionRate());
                    }
                }
            }
        }
    }

    /**
     * Model pricing rates per rateUnit tokens.
     */
    public static class ModelRate {
        private BigDecimal promptRate;
        private BigDecimal completionRate;
        private boolean free = false;

        public ModelRate() {
        }

        public ModelRate(BigDecimal promptRate, BigDecimal completionRate) {
            this(promptRate, completionRate, promptRate != null && completionRate != null
                    && BigDecimal.ZERO.compareTo(promptRate) == 0 && BigDecimal.ZERO.compareTo(completionRate) == 0);
        }

        public ModelRate(BigDecimal promptRate, BigDecimal completionRate, boolean free) {
            setPromptRate(promptRate);
            setCompletionRate(completionRate);
            this.free = free;
        }

        public BigDecimal getPromptRate() {
            return promptRate;
        }

        public void setPromptRate(BigDecimal promptRate) {
            if (promptRate != null && promptRate.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Prompt rate cannot be negative: " + promptRate);
            }
            this.promptRate = promptRate;
        }

        public BigDecimal getCompletionRate() {
            return completionRate;
        }

        public void setCompletionRate(BigDecimal completionRate) {
            if (completionRate != null && completionRate.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Completion rate cannot be negative: " + completionRate);
            }
            this.completionRate = completionRate;
        }

        public boolean isFree() {
            return free;
        }

        public void setFree(boolean free) {
            this.free = free;
        }
    }
}
