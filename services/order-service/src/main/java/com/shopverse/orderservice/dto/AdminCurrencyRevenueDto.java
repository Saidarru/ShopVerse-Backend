package com.shopverse.orderservice.dto;

import java.math.BigDecimal;

public record AdminCurrencyRevenueDto(
        String currency,
        long orderCount,
        BigDecimal grossVolume,
        BigDecimal refundedVolume
) {
}
