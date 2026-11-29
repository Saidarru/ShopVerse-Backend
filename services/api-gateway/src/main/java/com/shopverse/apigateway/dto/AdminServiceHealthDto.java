package com.shopverse.apigateway.dto;

import java.time.Instant;

public record AdminServiceHealthDto(
        String service,
        String status,
        long latencyMs,
        Instant checkedAt,
        String detail
) {
}
