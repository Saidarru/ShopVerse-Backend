package com.shopverse.apigateway.dto;

import java.time.Instant;
import java.util.List;

public record AdminHealthSummaryResponse(
        String overallStatus,
        Instant checkedAt,
        int totalServices,
        int upCount,
        int downCount,
        List<AdminServiceHealthDto> services
) {
}
