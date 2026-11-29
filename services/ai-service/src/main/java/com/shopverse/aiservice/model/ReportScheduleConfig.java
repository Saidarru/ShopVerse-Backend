package com.shopverse.aiservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Entity representing the administrative schedule configuration for daily/weekly operational reports.
 * Persisted in SQL Server / H2 in table ai_report_schedule_config.
 */
@Entity
@Table(name = "ai_report_schedule_config")
public class ReportScheduleConfig {

    @Id
    private Long id = 1L;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "frequency", nullable = false, length = 32)
    private String frequency = "DAILY"; // DAILY, WEEKLY

    @Column(name = "schedule_time", nullable = false, length = 16)
    private String scheduleTime = "08:00"; // HH:mm format

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "Asia/Kolkata";

    @Column(name = "scope", nullable = false, length = 64)
    private String scope = "FULL_PLATFORM";

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false, length = 255)
    private String updatedBy = "SYSTEM";

    public ReportScheduleConfig() {
    }

    public ReportScheduleConfig(Long id, boolean enabled, String frequency, String scheduleTime, String timezone, String scope, String updatedBy) {
        this.id = id != null ? id : 1L;
        this.enabled = enabled;
        this.frequency = frequency != null ? frequency : "DAILY";
        this.scheduleTime = scheduleTime != null ? scheduleTime : "08:00";
        this.timezone = timezone != null ? timezone : "Asia/Kolkata";
        this.scope = scope != null ? scope : "FULL_PLATFORM";
        this.updatedBy = updatedBy != null ? updatedBy : "SYSTEM";
        this.updatedAt = Instant.now();
    }

    @PrePersist
    @PreUpdate
    protected void onSave() {
        this.updatedAt = Instant.now();
        if (this.id == null) {
            this.id = 1L;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getFrequency() {
        return frequency;
    }

    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    public String getScheduleTime() {
        return scheduleTime;
    }

    public void setScheduleTime(String scheduleTime) {
        this.scheduleTime = scheduleTime;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public Instant getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(Instant lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public Instant getNextRunAt() {
        return nextRunAt;
    }

    public void setNextRunAt(Instant nextRunAt) {
        this.nextRunAt = nextRunAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
