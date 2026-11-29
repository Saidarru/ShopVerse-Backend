package com.shopverse.orderservice.dto;

import java.math.BigDecimal;

/**
 * Line item representation for inter-service order details and customer AI summaries.
 */
public record InternalOrderItemDto(
        Long productId,
        String productName,
        String sku,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
