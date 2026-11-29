package com.shopverse.aiservice.dto;

import com.shopverse.aiservice.model.ReportScheduleConfig;

import java.time.Instant;

/**
 * DTO representing the operational report schedule configuration and execution status.
 */
public record ReportScheduleConfigDto(
        Long id,
        boolean enabled,
        String frequency,
        String scheduleTime,
        String timezone,
        String scope,
        Instant lastRunAt,
        Instant nextRunAt,
        Instant updatedAt,
        String updatedBy
) {
    public static ReportScheduleConfigDto fromEntity(ReportScheduleConfig config) {
        return new ReportScheduleConfigDto(
                config.getId(),
                config.isEnabled(),
                config.getFrequency(),
                config.getScheduleTime(),
                config.getTimezone(),
                config.getScope(),
                config.getLastRunAt(),
                config.getNextRunAt(),
                config.getUpdatedAt(),
                config.getUpdatedBy()
        );
    }
}
