package com.shopverse.aiservice.model;

/**
 * Enumeration of distinct AI agent personas within the ShopVerse platform.
 * Enforces strict architectural and security isolation between customer-facing
 * shopping assistants and privileged administrative operations agents.
 */
public enum AgentType {
    /**
     * Customer AI Shopping Assistant.
     * Restricted to product catalog exploration, customer FAQ/policies,
     * and customer's own order lookup.
     */
    CUSTOMER,

    /**
     * Administrative Site Reliability & Operations Agent.
     * Accessible only by verified ROLE_ADMIN principals. Diagnoses service
     * health, Actuator endpoints, Prometheus metrics, and Kafka cluster state.
     */
    ADMIN_OPS
}
