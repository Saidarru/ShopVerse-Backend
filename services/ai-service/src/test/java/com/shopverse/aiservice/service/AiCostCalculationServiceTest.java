package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiPricingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AiCostCalculationServiceTest {

    private AiCostCalculationService costService;
    private AiPricingProperties pricingProperties;

    @BeforeEach
    void setUp() {
        pricingProperties = new AiPricingProperties();
        pricingProperties.setCurrency("USD");
        pricingProperties.setRateUnit(new BigDecimal("1000000"));
        pricingProperties.setVersion("2026-TEST");

        pricingProperties.setModels(Map.of(
                "gemini-2.5-flash", new AiPricingProperties.ModelRate(new BigDecimal("0.15"), new BigDecimal("0.60")),
                "gpt-4o", new AiPricingProperties.ModelRate(new BigDecimal("2.50"), new BigDecimal("10.00")),
                "mock", new AiPricingProperties.ModelRate(BigDecimal.ZERO, BigDecimal.ZERO, true)
        ));

        costService = new AiCostCalculationService(pricingProperties);
    }

    @Test
    @DisplayName("Calculates accurate cost using separate prompt and completion rates with BigDecimal precision")
    void testCalculatesAccurateCost() {
        // 10,000 prompt tokens * $0.15 / 1M = $0.0015
        // 5,000 completion tokens * $0.60 / 1M = $0.0030
        // Total = $0.004500
        var result = costService.calculateCost("gemini-2.5-flash", 10000, 5000);

        assertThat(result.pricingStatus()).isEqualTo("CALCULATED");
        assertThat(result.currency()).isEqualTo("USD");
        assertThat(result.estimatedCost()).isEqualByComparingTo(new BigDecimal("0.004500"));
        assertThat(result.estimatedCost().scale()).isEqualTo(6);
        assertThat(result.promptRate()).isEqualByComparingTo(new BigDecimal("0.15"));
        assertThat(result.completionRate()).isEqualByComparingTo(new BigDecimal("0.60"));
    }

    @Test
    @DisplayName("Unknown model returns UNKNOWN status and null cost rather than inventing zero or default price")
    void testUnknownModelReturnsUnknown() {
        var result = costService.calculateCost("unknown-model-xyz", 5000, 2000);

        assertThat(result.pricingStatus()).isEqualTo("UNKNOWN");
        assertThat(result.estimatedCost()).isNull();
        assertThat(result.currency()).isEqualTo("USD");
    }

    @Test
    @DisplayName("Free model returns FREE status and zero cost")
    void testFreeModelReturnsFreeStatus() {
        var result = costService.calculateCost("mock", 15000, 8000);

        assertThat(result.pricingStatus()).isEqualTo("FREE");
        assertThat(result.estimatedCost()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Null model identifier safely returns UNKNOWN")
    void testNullModelIdentifierSafelyReturnsUnknown() {
        var result = costService.calculateCost(null, 1000, 1000);

        assertThat(result.pricingStatus()).isEqualTo("UNKNOWN");
        assertThat(result.estimatedCost()).isNull();
    }

    @Test
    @DisplayName("Missing tokens (both null) returns UNKNOWN cost")
    void testMissingTokensReturnsUnknown() {
        var result = costService.calculateCost("gemini-2.5-flash", null, null);

        assertThat(result.pricingStatus()).isEqualTo("UNKNOWN");
        assertThat(result.estimatedCost()).isNull();
    }

    @Test
    @DisplayName("Prefix match correctly resolves versioned model identifiers")
    void testPrefixMatchResolvesVersionedModel() {
        var result = costService.calculateCost("gemini-2.5-flash-001", 1000000, 0);

        assertThat(result.pricingStatus()).isEqualTo("CALCULATED");
        assertThat(result.estimatedCost()).isEqualByComparingTo(new BigDecimal("0.150000"));
    }

    @Test
    @DisplayName("Strictly verifies HALF_UP midpoint rounding: $0.0000005 rounds up to $0.000001 (not down to even 0)")
    void testHalfUpMidpointRounding() {
        // Configure model with $0.50 per 1M tokens: 1 token = 1 * 0.50 / 1,000,000 = $0.0000005 (exact midpoint)
        var testPricing = new AiPricingProperties();
        testPricing.setRateUnit(new BigDecimal("1000000"));
        testPricing.setModels(Map.of(
                "midpoint-model", new AiPricingProperties.ModelRate(new BigDecimal("0.50"), BigDecimal.ZERO)
        ));
        var testService = new AiCostCalculationService(testPricing);

        var result = testService.calculateCost("midpoint-model", 1, 0);

        assertThat(result.pricingStatus()).isEqualTo("CALCULATED");
        // Under HALF_UP, 0.0000005 rounds UP to 0.000001
        // Under HALF_EVEN, it would round DOWN to 0.000000 because 0 is even
        assertThat(result.estimatedCost()).isEqualByComparingTo(new BigDecimal("0.000001"));
        assertThat(result.estimatedCost().scale()).isEqualTo(6);
    }

    @Test
    @DisplayName("Configuration validation rejects negative prompt or completion rates")
    void testRejectsNegativePricingRates() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                new AiPricingProperties.ModelRate(new BigDecimal("-0.15"), new BigDecimal("0.60")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be negative");

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                new AiPricingProperties.ModelRate(new BigDecimal("0.15"), new BigDecimal("-0.60")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be negative");
    }

    @Test
    @DisplayName("Configuration accepts explicit zero rates for free models")
    void testAcceptsZeroRatesForFreeModels() {
        var rate = new AiPricingProperties.ModelRate(BigDecimal.ZERO, BigDecimal.ZERO, true);
        assertThat(rate.isFree()).isTrue();
        assertThat(rate.getPromptRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(rate.getCompletionRate()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
