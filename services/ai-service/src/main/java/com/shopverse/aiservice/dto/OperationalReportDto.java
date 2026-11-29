package com.shopverse.aiservice.dto;

import com.shopverse.aiservice.model.OperationalReport;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record OperationalReportDto(
        UUID id,
        LocalDate reportDate,
        String reportTimezone,
        Instant generatedAt,
        String status,
        String healthSummary,
        String servicesAnalyzed,
        String rawEvidenceJson,
        String recommendationsJson,
        Instant createdAt,
        String createdBy
) {
    public static OperationalReportDto fromEntity(OperationalReport report) {
        return new OperationalReportDto(
                report.getId(),
                report.getReportDate(),
                report.getReportTimezone(),
                report.getGeneratedAt(),
                report.getStatus(),
                report.getHealthSummary(),
                report.getServicesAnalyzed(),
                report.getRawEvidenceJson(),
                report.getRecommendationsJson(),
                report.getCreatedAt(),
                report.getCreatedBy()
        );
    }
}
