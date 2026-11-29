package com.shopverse.aiservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Configuration properties for AI daily usage quotas and budget safeguards.
 *
 * Requirements:
 * - Disabled by default so that deployments without an approved financial budget
 *   run without arbitrary monetary rejections.
 * - Supports independent daily token and cost limits per user (customer vs admin)
 *   and global daily budgets.
 */
@Component
@ConfigurationProperties(prefix = "ai.budget")
public class AiBudgetProperties {

    /**
     * Master switch for quota and budget enforcement.
     * Default: false (disabled until explicitly enabled in production/operational config).
     */
    private boolean enabled = false;

    /**
     * Maximum daily tokens a single customer user can consume (prompt + completion).
     */
    private Long customerDailyTokenLimit = 100000L;

    /**
     * Maximum daily tokens an admin user can consume for diagnostic operations.
     */
    private Long adminDailyTokenLimit = 500000L;

    /**
     * Optional monetary daily cost ceiling per customer in USD.
     */
    private BigDecimal customerDailyCostLimit;

    /**
     * Optional monetary daily cost ceiling per admin in USD.
     */
    private BigDecimal adminDailyCostLimit;

    /**
     * Optional global platform-wide daily token budget.
     */
    private Long globalDailyTokenBudget;

    /**
     * Optional global platform-wide daily monetary budget in USD.
     */
    private BigDecimal globalDailyCostBudget;

    /**
     * Estimated token amount reserved during pre-call concurrency checks.
     * Reconciled with actual provider-reported tokens once call completes.
     */
    private int estimatedTurnTokens = 1500;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Long getCustomerDailyTokenLimit() {
        return customerDailyTokenLimit;
    }

    public void setCustomerDailyTokenLimit(Long customerDailyTokenLimit) {
        this.customerDailyTokenLimit = customerDailyTokenLimit;
    }

    public Long getAdminDailyTokenLimit() {
        return adminDailyTokenLimit;
    }

    public void setAdminDailyTokenLimit(Long adminDailyTokenLimit) {
        this.adminDailyTokenLimit = adminDailyTokenLimit;
    }

    public BigDecimal getCustomerDailyCostLimit() {
        return customerDailyCostLimit;
    }

    public void setCustomerDailyCostLimit(BigDecimal customerDailyCostLimit) {
        this.customerDailyCostLimit = customerDailyCostLimit;
    }

    public BigDecimal getAdminDailyCostLimit() {
        return adminDailyCostLimit;
    }

    public void setAdminDailyCostLimit(BigDecimal adminDailyCostLimit) {
        this.adminDailyCostLimit = adminDailyCostLimit;
    }

    public Long getGlobalDailyTokenBudget() {
        return globalDailyTokenBudget;
    }

    public void setGlobalDailyTokenBudget(Long globalDailyTokenBudget) {
        this.globalDailyTokenBudget = globalDailyTokenBudget;
    }

    public BigDecimal getGlobalDailyCostBudget() {
        return globalDailyCostBudget;
    }

    public void setGlobalDailyCostBudget(BigDecimal globalDailyCostBudget) {
        this.globalDailyCostBudget = globalDailyCostBudget;
    }

    public int getEstimatedTurnTokens() {
        return estimatedTurnTokens;
    }

    public void setEstimatedTurnTokens(int estimatedTurnTokens) {
        this.estimatedTurnTokens = estimatedTurnTokens;
    }
}
