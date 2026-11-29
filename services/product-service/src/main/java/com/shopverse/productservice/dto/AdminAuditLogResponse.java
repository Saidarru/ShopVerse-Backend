package com.shopverse.productservice.dto;

import com.shopverse.productservice.entity.AdminAuditLog;

import java.time.LocalDateTime;

public record AdminAuditLogResponse(
        String auditId,
        Long actorUserId,
        String actorEmail,
        String actionType,
        String domain,
        String resourceType,
        String resourceId,
        String beforeState,
        String afterState,
        String reason,
        String correlationId,
        LocalDateTime createdAt
) {
    public static AdminAuditLogResponse fromEntity(AdminAuditLog log) {
        return new AdminAuditLogResponse(
                log.getAuditId(),
                log.getActorUserId(),
                log.getActorEmail(),
                log.getActionType(),
                log.getDomain(),
                log.getResourceType(),
                log.getResourceId(),
                log.getBeforeState(),
                log.getAfterState(),
                log.getReason(),
                log.getCorrelationId(),
                log.getCreatedAt()
        );
    }
}
