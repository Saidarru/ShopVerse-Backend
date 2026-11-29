package com.shopverse.apigateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Externalized configuration for Gateway AI rate limiting.
 *
 * Requirements:
 * - Independent rate limits for customer chat, customer MCP, and admin AI.
 * - Single-instance in-memory token bucket rate limiting designed for 8 GB RAM constraints.
 * - Documented: Limits are in-memory per gateway instance and reset on process restart.
 */
@Component
@ConfigurationProperties(prefix = "shopverse.gateway.rate-limit")
public class AiRateLimitProperties {

    /**
     * Master toggle for Gateway AI rate limiting.
     */
    private boolean enabled = true;

    /**
     * Maximum burst capacity for customer AI chat endpoints (/api/v1/ai/chat/**, /api/v1/ai/conversations/**).
     */
    private int customerChatCapacity = 20;

    /**
     * Refill rate in tokens per minute for customer chat.
     */
    private int customerChatTokensPerMinute = 20;

    /**
     * Maximum burst capacity for customer MCP endpoints (/api/v1/ai/mcp/customer/**).
     */
    private int customerMcpCapacity = 30;

    /**
     * Refill rate in tokens per minute for customer MCP.
     */
    private int customerMcpTokensPerMinute = 30;

    /**
     * Maximum burst capacity for admin AI endpoints (/api/v1/ai/admin/**, /api/v1/ai/mcp/admin/**).
     */
    private int adminCapacity = 60;

    /**
     * Refill rate in tokens per minute for admin AI endpoints.
     */
    private int adminTokensPerMinute = 60;

    /**
     * Maximum number of active user buckets in memory to prevent memory leaks under 8 GB RAM.
     */
    private int maxTrackedUsers = 10000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getCustomerChatCapacity() {
        return customerChatCapacity;
    }

    public void setCustomerChatCapacity(int customerChatCapacity) {
        this.customerChatCapacity = customerChatCapacity;
    }

    public int getCustomerChatTokensPerMinute() {
        return customerChatTokensPerMinute;
    }

    public void setCustomerChatTokensPerMinute(int customerChatTokensPerMinute) {
        this.customerChatTokensPerMinute = customerChatTokensPerMinute;
    }

    public int getCustomerMcpCapacity() {
        return customerMcpCapacity;
    }

    public void setCustomerMcpCapacity(int customerMcpCapacity) {
        this.customerMcpCapacity = customerMcpCapacity;
    }

    public int getCustomerMcpTokensPerMinute() {
        return customerMcpTokensPerMinute;
    }

    public void setCustomerMcpTokensPerMinute(int customerMcpTokensPerMinute) {
        this.customerMcpTokensPerMinute = customerMcpTokensPerMinute;
    }

    public int getAdminCapacity() {
        return adminCapacity;
    }

    public void setAdminCapacity(int adminCapacity) {
        this.adminCapacity = adminCapacity;
    }

    public int getAdminTokensPerMinute() {
        return adminTokensPerMinute;
    }

    public void setAdminTokensPerMinute(int adminTokensPerMinute) {
        this.adminTokensPerMinute = adminTokensPerMinute;
    }

    public int getMaxTrackedUsers() {
        return maxTrackedUsers;
    }

    public void setMaxTrackedUsers(int maxTrackedUsers) {
        this.maxTrackedUsers = maxTrackedUsers;
    }
}
