package com.shopverse.aiservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating the operational report generation schedule.
 */
public record UpdateReportScheduleRequest(
        @NotNull(message = "enabled flag is required")
        Boolean enabled,

        @NotNull(message = "frequency is required")
        @Pattern(regexp = "^(?i)(DAILY|WEEKLY)$", message = "frequency must be DAILY or WEEKLY")
        String frequency,

        @NotNull(message = "scheduleTime is required")
        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "scheduleTime must be in 24-hour HH:mm format (e.g. 08:00)")
        String scheduleTime,

        @NotNull(message = "timezone is required")
        @Size(min = 1, max = 64, message = "timezone must be between 1 and 64 characters")
        String timezone,

        @NotNull(message = "scope is required")
        @Size(min = 1, max = 64, message = "scope must be between 1 and 64 characters")
        String scope
) {
}
