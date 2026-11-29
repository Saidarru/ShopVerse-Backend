package com.shopverse.cartservice.client.dto;

import java.math.BigDecimal;

public record OrderItemResponseDto(
        Long id,
        String reservationId,
        Long productId,
        String productName,
        String sku,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal
) {
}

