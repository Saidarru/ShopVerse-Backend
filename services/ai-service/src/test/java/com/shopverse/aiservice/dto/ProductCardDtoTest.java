package com.shopverse.aiservice.dto;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProductCardDtoTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Should create ProductCardDto from ProductSummaryDto when in stock")
    void fromSummary_inStock() {
        ProductSummaryDto summary = new ProductSummaryDto(
                101L,
                "Wireless Noise-Canceling Headphones",
                "High-fidelity Bluetooth headphones",
                "WH-1000XM5",
                BigDecimal.valueOf(349.99),
                15,
                "Electronics",
                "ACTIVE",
                "2026-11-18T10:00:00",
                "https://images.unsplash.com/photo-headphones"
        );

        ProductCardDto card = ProductCardDto.fromSummary(summary);

        assertThat(card.id()).isEqualTo(101L);
        assertThat(card.sku()).isEqualTo("WH-1000XM5");
        assertThat(card.name()).isEqualTo("Wireless Noise-Canceling Headphones");
        assertThat(card.description()).isEqualTo("High-fidelity Bluetooth headphones");
        assertThat(card.price()).isEqualByComparingTo(BigDecimal.valueOf(349.99));
        assertThat(card.currency()).isEqualTo("USD");
        assertThat(card.category()).isEqualTo("Electronics");
        assertThat(card.stockQuantity()).isEqualTo(15);
        assertThat(card.inStock()).isTrue();
        assertThat(card.imageUrl()).isEqualTo("https://images.unsplash.com/photo-headphones");
        assertThat(card.canAddToCart()).isTrue();
    }

    @Test
    @DisplayName("Should create ProductCardDto from ProductSummaryDto when out of stock")
    void fromSummary_outOfStock() {
        ProductSummaryDto summary = new ProductSummaryDto(
                102L,
                "Vintage Mechanical Keyboard",
                "Retro mechanical switches",
                "KB-VINTAGE-01",
                BigDecimal.valueOf(129.50),
                0,
                "Accessories",
                "ACTIVE",
                "2026-11-18T10:00:00",
                null
        );

        ProductCardDto card = ProductCardDto.fromSummary(summary);

        assertThat(card.id()).isEqualTo(102L);
        assertThat(card.stockQuantity()).isEqualTo(0);
        assertThat(card.inStock()).isFalse();
        assertThat(card.canAddToCart()).isFalse();
        assertThat(card.imageUrl()).isNull();
    }

    @Test
    @DisplayName("Should serialize and deserialize ProductCardDto list via Jackson")
    void jacksonSerializationRoundtrip() throws Exception {
        ProductCardDto card = new ProductCardDto(
                42L,
                "SKU-42",
                "Smart Watch",
                "AMOLED display smartwatch",
                BigDecimal.valueOf(199.99),
                "USD",
                "Wearables",
                5,
                true,
                "https://example.com/watch.jpg",
                true
        );

        List<ProductCardDto> list = List.of(card);
        String json = objectMapper.writeValueAsString(list);
        assertThat(json).contains("\"id\":42").contains("\"canAddToCart\":true");

        List<ProductCardDto> deserialized = objectMapper.readValue(json, new TypeReference<List<ProductCardDto>>() {});
        assertThat(deserialized).hasSize(1);
        ProductCardDto actual = deserialized.get(0);
        assertThat(actual.id()).isEqualTo(42L);
        assertThat(actual.sku()).isEqualTo("SKU-42");
        assertThat(actual.name()).isEqualTo("Smart Watch");
        assertThat(actual.price()).isEqualByComparingTo(BigDecimal.valueOf(199.99));
        assertThat(actual.inStock()).isTrue();
        assertThat(actual.canAddToCart()).isTrue();
    }
}
