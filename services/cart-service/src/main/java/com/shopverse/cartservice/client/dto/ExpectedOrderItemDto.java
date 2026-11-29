package com.shopverse.cartservice.client.dto;

import java.math.BigDecimal;

public record ExpectedOrderItemDto(
        Long productId,
        Integer quantity,
        BigDecimal expectedUnitPrice
) {
}
