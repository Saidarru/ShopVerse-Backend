package com.shopverse.apigateway.dto;

import java.util.List;

public record AdminAggregatedAuditLogResponse(
        List<AdminAggregatedAuditLogItem> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        List<AdminAuditPartialFailureDto> partialFailures
) {
}
