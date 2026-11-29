package com.shopverse.orderservice.event;

import java.math.BigDecimal;

public record OrderCreatedItem(
        Long productId,
        String productName,
        String sku,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal
) {
}

