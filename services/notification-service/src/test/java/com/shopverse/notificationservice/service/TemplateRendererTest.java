package com.shopverse.notificationservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateRendererTest {

    private TemplateRenderer renderer;

    @BeforeEach
    void setUp() {
        renderer = new TemplateRenderer(new DefaultResourceLoader());
    }

    @Test
    @DisplayName("renderHtml: substitutes name and frontendUrl correctly")
    void renderHtml_SubstitutesValues() {
        String html = renderer.renderHtml("Jane Doe", "http://localhost:3000");

        assertThat(html).contains("Welcome, Jane Doe!");
        assertThat(html).contains("href=\"http://localhost:3000\"");
        assertThat(html).contains("ShopVerse");
    }

    @Test
    @DisplayName("renderHtml: safely escapes special characters and potential XSS in user name")
    void renderHtml_EscapesHtmlCharacters() {
        String maliciousName = "<script>alert('xss')</script> & \"Tom & Jerry\"";
        String html = renderer.renderHtml(maliciousName, "http://localhost:3000");

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt; &amp; &quot;Tom &amp; Jerry&quot;");
    }

    @Test
    @DisplayName("renderHtml: falls back to default customer greeting when name is null or blank")
    void renderHtml_FallbackOnBlankName() {
        String htmlWithNull = renderer.renderHtml(null, "http://localhost:3000");
        assertThat(htmlWithNull).contains("Welcome, Valued Customer!");

        String htmlWithBlank = renderer.renderHtml("   ", "http://localhost:3000");
        assertThat(htmlWithBlank).contains("Welcome, Valued Customer!");
    }

    @Test
    @DisplayName("renderPlainText: provides clean text alternative without HTML tags")
    void renderPlainText_CleanAlternative() {
        String text = renderer.renderPlainText("Jane Doe", "http://localhost:3000");

        assertThat(text).contains("Welcome to ShopVerse!");
        assertThat(text).contains("Hello, Jane Doe!");
        assertThat(text).contains("http://localhost:3000");
        assertThat(text).doesNotContain("<html>");
        assertThat(text).doesNotContain("<div>");
    }

    @Test
    @DisplayName("renderOrderCancellationHtml: renders order number, cancel reason, and amount")
    void renderOrderCancellationHtml_RendersValues() {
        com.shopverse.notificationservice.event.OrderCancelledEvent event = new com.shopverse.notificationservice.event.OrderCancelledEvent(
                "evt-101",
                "ORDER_CANCELLED",
                java.time.Instant.now(),
                "ORD-999-CAN",
                42L,
                "buyer@example.com",
                new java.math.BigDecimal("199.99"),
                "USD",
                "Customer changed mind",
                java.util.List.of()
        );

        String html = renderer.renderOrderCancellationHtml(event, "Jane Doe", "http://localhost:3000");

        assertThat(html).contains("Jane Doe");
        assertThat(html).contains("ORD-999-CAN");
        assertThat(html).contains("Customer changed mind");
        assertThat(html).contains("199.99 USD");
    }

    @Test
    @DisplayName("renderOrderCancellationPlainText: provides clean text alternative for cancellation")
    void renderOrderCancellationPlainText_CleanAlternative() {
        com.shopverse.notificationservice.event.OrderCancelledEvent event = new com.shopverse.notificationservice.event.OrderCancelledEvent(
                "evt-101",
                "ORDER_CANCELLED",
                java.time.Instant.now(),
                "ORD-999-CAN",
                42L,
                "buyer@example.com",
                new java.math.BigDecimal("199.99"),
                "USD",
                "Customer changed mind",
                java.util.List.of()
        );

        String text = renderer.renderOrderCancellationPlainText(event, "Jane Doe", "http://localhost:3000");

        assertThat(text).contains("ORD-999-CAN");
        assertThat(text).contains("Customer changed mind");
        assertThat(text).contains("199.99 USD");
        assertThat(text).doesNotContain("<html>");
    }
}

