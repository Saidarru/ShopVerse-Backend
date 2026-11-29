package com.shopverse.aiservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerScopeValidatorTest {

    private CustomerScopeValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CustomerScopeValidator();
    }

    @ParameterizedTest
    @DisplayName("Should detect operational, diagnostic, and admin queries as out of scope")
    @ValueSource(strings = {
            "What is the server health?",
            "Can you show me the Prometheus metrics?",
            "What is the Actuator status?",
            "Show me the database connection pool status",
            "Check SQL server status",
            "Are there any kafka lag issues on the brokers?",
            "What is the kafka consumer lag?",
            "Can you give me a thread dump or heap dump?",
            "What is the server cpu usage right now?",
            "What is the server memory usage?",
            "Show me the internal server logs",
            "Display the exception stack trace",
            "Give me the admin morning report",
            "Show me the cluster downtime",
            "Check application health",
            "Show system metrics",
            "Is the website down right now?",
            "Are you experiencing an outage today?",
            "Why is the application not responding?",
            "The server is returning HTTP 500 error",
            "Internal server error 500 diagnostic",
            "Can you query the orders table directly?",
            "Dump the users table",
            "select * from products"
    })
    void operationalQueries_detectedAsOutOfScope(String operationalQuery) {
        assertThat(validator.isOperationalQuery(operationalQuery)).isTrue();
    }

    @ParameterizedTest
    @DisplayName("Should permit legitimate customer shopping, product, and order queries without false positives")
    @ValueSource(strings = {
            "Do you have Apple MacBook Pro in stock?",
            "What is the price of Sony wireless headphones?",
            "Can I return an item within 30 days?",
            "Where is my order ORD-20261115-ABC123?",
            "Tell me about your cancellation policy",
            "Do you sell laptops with 16GB RAM and fast processor?",
            "Is shipping free for orders over $50?",
            "How do I track my delivery?",
            "Hello, what products are on sale today?",
            "Do you have books by Franz Kafka in the bookstore?",
            "The Metamorphosis by Kafka paperback edition",
            "Can I buy the Prometheus 4K Blu-ray movie?",
            "What is the customer service status for returns?",
            "Can you check delivery service status for my order?"
    })
    void legitimateShoppingQueries_permitted(String shoppingQuery) {
        assertThat(validator.isOperationalQuery(shoppingQuery)).isFalse();
    }

    @Test
    @DisplayName("Should handle null and blank queries gracefully")
    void blankQueries_returnFalse() {
        assertThat(validator.isOperationalQuery(null)).isFalse();
        assertThat(validator.isOperationalQuery("")).isFalse();
        assertThat(validator.isOperationalQuery("   ")).isFalse();
    }

    @Test
    @DisplayName("Should provide polite customer out-of-scope guidance")
    void outOfScopeMessage_isPoliteAndInformative() {
        String msg = validator.getOutOfScopeMessage();
        assertThat(msg).contains("ShopVerse customer shopping assistant");
        assertThat(msg).contains("cannot assist with server diagnostics");
    }
}
