package com.shopverse.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "admin_audit_logs")
public class AdminAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "audit_id", nullable = false, unique = true, length = 64, updatable = false)
    private String auditId;

    @Column(name = "actor_user_id", nullable = false, updatable = false)
    private Long actorUserId;

    @Column(name = "actor_email", nullable = false, length = 255, updatable = false)
    private String actorEmail;

    @Column(name = "action_type", nullable = false, length = 80, updatable = false)
    private String actionType;

    @Column(name = "domain", nullable = false, length = 40, updatable = false)
    private String domain;

    @Column(name = "resource_type", nullable = false, length = 60, updatable = false)
    private String resourceType;

    @Column(name = "resource_id", nullable = false, length = 100, updatable = false)
    private String resourceId;

    @Column(name = "before_state", length = 2000, columnDefinition = "NVARCHAR(2000)", updatable = false)
    private String beforeState;

    @Column(name = "after_state", length = 2000, columnDefinition = "NVARCHAR(2000)", updatable = false)
    private String afterState;

    @Column(name = "reason", length = 500, columnDefinition = "NVARCHAR(500)", updatable = false)
    private String reason;

    @Column(name = "correlation_id", length = 64, updatable = false)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    protected AdminAuditLog() {
    }

    public static AdminAuditLog create(
            Long actorUserId,
            String actorEmail,
            String actionType,
            String domain,
            String resourceType,
            String resourceId,
            String beforeState,
            String afterState,
            String reason,
            String correlationId) {
        AdminAuditLog entry = new AdminAuditLog();
        entry.auditId = UUID.randomUUID().toString();
        entry.actorUserId = actorUserId != null ? actorUserId : 0L;
        entry.actorEmail = truncate(actorEmail != null && !actorEmail.isBlank() ? actorEmail : "system@shopverse.com", 255);
        entry.actionType = truncate(actionType, 80);
        entry.domain = truncate(domain != null && !domain.isBlank() ? domain.toUpperCase() : "ORDER", 40);
        entry.resourceType = truncate(resourceType, 60);
        entry.resourceId = truncate(resourceId, 100);
        entry.beforeState = truncate(beforeState, 2000);
        entry.afterState = truncate(afterState, 2000);
        entry.reason = truncate(reason, 500);
        entry.correlationId = truncate(correlationId, 64);
        entry.createdAt = LocalDateTime.now();
        return entry;
    }

    @PrePersist
    protected void onCreate() {
        if (this.auditId == null) {
            this.auditId = UUID.randomUUID().toString();
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    public Long getId() {
        return id;
    }

    public String getAuditId() {
        return auditId;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public String getActionType() {
        return actionType;
    }

    public String getDomain() {
        return domain;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public String getBeforeState() {
        return beforeState;
    }

    public String getAfterState() {
        return afterState;
    }

    public String getReason() {
        return reason;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
