package com.shopverse.aiservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Entity storing daily automated system diagnostics and synthesized operational summaries.
 */
@Entity
@Table(name = "ai_operational_reports")
public class OperationalReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "report_timezone", nullable = false, length = 64)
    private String reportTimezone = "Asia/Kolkata";

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    @Column(name = "status", nullable = false, length = 32)
    private String status; // HEALTHY, DEGRADED, CRITICAL

    @Column(name = "health_summary", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String healthSummary;

    @Column(name = "services_analyzed", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String servicesAnalyzed;

    @Column(name = "raw_evidence_json", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String rawEvidenceJson;

    @Column(name = "recommendations_json", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String recommendationsJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy = "SYSTEM_SCHEDULER";

    public OperationalReport() {
    }

    public OperationalReport(
            LocalDate reportDate,
            String reportTimezone,
            Instant generatedAt,
            String status,
            String healthSummary,
            String servicesAnalyzed,
            String rawEvidenceJson,
            String recommendationsJson,
            String createdBy) {
        this.reportDate = reportDate;
        this.reportTimezone = reportTimezone != null ? reportTimezone : "Asia/Kolkata";
        this.generatedAt = generatedAt != null ? generatedAt : Instant.now();
        this.status = status != null ? status : "HEALTHY";
        this.healthSummary = healthSummary;
        this.servicesAnalyzed = servicesAnalyzed;
        this.rawEvidenceJson = rawEvidenceJson;
        this.recommendationsJson = recommendationsJson;
        this.createdBy = createdBy != null ? createdBy : "SYSTEM_SCHEDULER";
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.generatedAt == null) {
            this.generatedAt = now;
        }
        if (this.reportTimezone == null) {
            this.reportTimezone = "Asia/Kolkata";
        }
        if (this.createdBy == null) {
            this.createdBy = "SYSTEM_SCHEDULER";
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public LocalDate getReportDate() {
        return reportDate;
    }

    public void setReportDate(LocalDate reportDate) {
        this.reportDate = reportDate;
    }

    public String getReportTimezone() {
        return reportTimezone;
    }

    public void setReportTimezone(String reportTimezone) {
        this.reportTimezone = reportTimezone;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(Instant generatedAt) {
        this.generatedAt = generatedAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getHealthSummary() {
        return healthSummary;
    }

    public void setHealthSummary(String healthSummary) {
        this.healthSummary = healthSummary;
    }

    public String getServicesAnalyzed() {
        return servicesAnalyzed;
    }

    public void setServicesAnalyzed(String servicesAnalyzed) {
        this.servicesAnalyzed = servicesAnalyzed;
    }

    public String getRawEvidenceJson() {
        return rawEvidenceJson;
    }

    public void setRawEvidenceJson(String rawEvidenceJson) {
        this.rawEvidenceJson = rawEvidenceJson;
    }

    public String getRecommendationsJson() {
        return recommendationsJson;
    }

    public void setRecommendationsJson(String recommendationsJson) {
        this.recommendationsJson = recommendationsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}
