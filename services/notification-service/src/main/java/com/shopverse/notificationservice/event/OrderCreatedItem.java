package com.shopverse.notificationservice.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * Line item DTO representing a purchased product inside {@link OrderCreatedEvent}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderCreatedItem(
        Long productId,
        String productName,
        String sku,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal
) {
    public boolean isValid() {
        return productId != null && productId > 0
                && productName != null && !productName.isBlank()
                && unitPrice != null && unitPrice.compareTo(BigDecimal.ZERO) >= 0
                && quantity != null && quantity > 0
                && lineTotal != null && lineTotal.compareTo(BigDecimal.ZERO) >= 0;
    }
}

