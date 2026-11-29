package com.shopverse.apigateway.dto;

public record AdminAggregatedAuditLogItem(
        String domain,
        Long id,
        Long actorUserId,
        String actorEmail,
        String actionType,
        String resourceType,
        String resourceId,
        String beforeState,
        String afterState,
        String reason,
        String correlationId,
        String createdAt
) {
}
