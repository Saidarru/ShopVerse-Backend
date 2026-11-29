package com.shopverse.aiservice.client.dto;

import java.math.BigDecimal;

/**
 * Line item representation for order details in customer AI.
 */
public record OrderItemDto(
        Long productId,
        String productName,
        String sku,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
