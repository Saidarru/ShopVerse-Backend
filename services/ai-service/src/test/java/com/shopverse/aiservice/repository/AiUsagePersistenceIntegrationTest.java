package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.config.AiBudgetProperties;
import com.shopverse.aiservice.config.AiPricingProperties;
import com.shopverse.aiservice.config.TestAiConfig;
import com.shopverse.aiservice.model.TokenUsageRecord;
import com.shopverse.aiservice.service.AiBudgetService;
import com.shopverse.aiservice.service.AiCostCalculationService;
import com.shopverse.aiservice.service.AiUsageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
@Transactional
class AiUsagePersistenceIntegrationTest {

    @Autowired
    private TokenUsageRepository tokenUsageRepository;

    private AiUsageService usageService;
    private AiCostCalculationService costCalculationService;
    private AiBudgetService budgetService;

    @BeforeEach
    void setUp() {
        AiPricingProperties pricingProps = new AiPricingProperties();
        pricingProps.setCurrency("USD");
        pricingProps.setRateUnit(new BigDecimal("1000000"));
        pricingProps.setModels(Map.of(
                "gemini-2.5-flash", new AiPricingProperties.ModelRate(new BigDecimal("0.15"), new BigDecimal("0.60")),
                "gemini-3.5-flash-lite", new AiPricingProperties.ModelRate(new BigDecimal("0.10"), new BigDecimal("0.40")),
                "mock", new AiPricingProperties.ModelRate(BigDecimal.ZERO, BigDecimal.ZERO, true)
        ));

        costCalculationService = new AiCostCalculationService(pricingProps);
        AiBudgetProperties budgetProps = new AiBudgetProperties();
        budgetProps.setEnabled(false);
        budgetService = new AiBudgetService(budgetProps, tokenUsageRepository);

        usageService = new AiUsageService(tokenUsageRepository, costCalculationService, budgetService, budgetProps);
    }

    @Test
    @DisplayName("Persists token usage record with calculated cost and verified metadata independently from messages")
    void testPersistsUsageRecord() {
        UUID convId = UUID.randomUUID();
        TokenUsageRecord record = usageService.recordUsage(
                "user-100", "CUSTOMER", convId, "gemini", "gemini-2.5-flash",
                20000, 10000, 30000, "SUCCESS", null
        );

        assertThat(record.getId()).isNotNull();
        assertThat(record.getUserId()).isEqualTo("user-100");
        assertThat(record.getAgentType()).isEqualTo("CUSTOMER");
        assertThat(record.getPromptTokens()).isEqualTo(20000);
        assertThat(record.getCompletionTokens()).isEqualTo(10000);
        assertThat(record.getTotalTokens()).isEqualTo(30000);
        // Cost: 20000 * 0.15/1M ($0.003) + 10000 * 0.60/1M ($0.006) = $0.009000
        assertThat(record.getEstimatedCost()).isEqualByComparingTo(new BigDecimal("0.009000"));
        assertThat(record.getPricingStatus()).isEqualTo("CALCULATED");
        assertThat(record.getRequestOutcome()).isEqualTo("SUCCESS");
        assertThat(record.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("Aggregates daily summary across customer and admin personas accurately")
    void testDailySummaryAggregation() {
        // Customer turn 1
        usageService.recordUsage("cust-1", "CUSTOMER", UUID.randomUUID(), "gemini", "gemini-2.5-flash",
                10000, 5000, 15000, "SUCCESS", null);
        // Customer turn 2
        usageService.recordUsage("cust-2", "CUSTOMER", UUID.randomUUID(), "gemini", "gemini-2.5-flash",
                20000, 10000, 30000, "SUCCESS", null);
        // Admin turn 1
        usageService.recordUsage("admin-1", "ADMIN_OPS", UUID.randomUUID(), "gemini", "gemini-3.5-flash-lite",
                50000, 20000, 70000, "SUCCESS", null);
        // Failed turn
        usageService.recordUsage("cust-3", "CUSTOMER", UUID.randomUUID(), "gemini", "gemini-2.5-flash",
                null, null, null, "FAILURE", null);

        var summary = usageService.getDailySummary(LocalDate.now(ZoneOffset.UTC));

        assertThat(summary.totalRequests()).isEqualTo(4);
        assertThat(summary.totalTokens()).isEqualTo(115000L); // 15000 + 30000 + 70000
        assertThat(summary.byAgentType()).containsKey("CUSTOMER");
        assertThat(summary.byAgentType()).containsKey("ADMIN_OPS");

        var customerUsage = summary.byAgentType().get("CUSTOMER");
        assertThat(customerUsage.requests()).isEqualTo(3);
        assertThat(customerUsage.totalTokens()).isEqualTo(45000L);

        var adminUsage = summary.byAgentType().get("ADMIN_OPS");
        assertThat(adminUsage.requests()).isEqualTo(1);
        assertThat(adminUsage.totalTokens()).isEqualTo(70000L);

        assertThat(summary.requestOutcomes()).containsEntry("SUCCESS", 3L);
        assertThat(summary.requestOutcomes()).containsEntry("FAILURE", 1L);
    }

    @Test
    @DisplayName("Customer user summary reflects only their own usage and does not leak others' tokens")
    void testCustomerUserSummaryIsolation() {
        usageService.recordUsage("customer-alice", "CUSTOMER", UUID.randomUUID(), "gemini", "gemini-2.5-flash",
                1000, 500, 1500, "SUCCESS", null);
        usageService.recordUsage("customer-bob", "CUSTOMER", UUID.randomUUID(), "gemini", "gemini-2.5-flash",
                50000, 25000, 75000, "SUCCESS", null);

        var aliceSummary = usageService.getUserDailySummary("customer-alice", LocalDate.now(ZoneOffset.UTC));

        assertThat(aliceSummary.userId()).isEqualTo("customer-alice");
        assertThat(aliceSummary.totalRequests()).isEqualTo(1);
        assertThat(aliceSummary.totalTokens()).isEqualTo(1500);
        // Alice cannot see Bob's 75,000 tokens
        assertThat(aliceSummary.totalTokens()).isNotEqualTo(76500L);
    }
}
