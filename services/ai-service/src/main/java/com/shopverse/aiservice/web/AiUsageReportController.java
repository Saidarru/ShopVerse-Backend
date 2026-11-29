package com.shopverse.aiservice.web;

import com.shopverse.aiservice.dto.BudgetStatusDto;
import com.shopverse.aiservice.dto.DailyUsageSummaryDto;
import com.shopverse.aiservice.dto.UserUsageSummaryDto;
import com.shopverse.aiservice.service.AiUsageService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Controller exposing AI token usage and budget analytics.
 *
 * Security:
 * - /api/v1/ai/admin/usage/** strictly requires ROLE_ADMIN.
 * - /api/v1/ai/usage/my-summary requires authenticated user and derives identity strictly from JWT subject.
 */
@RestController
public class AiUsageReportController {

    private final AiUsageService usageService;

    public AiUsageReportController(AiUsageService usageService) {
        this.usageService = usageService;
    }

    /**
     * Retrieves daily platform-wide usage and cost aggregation.
     * Admin only.
     */
    @GetMapping("/api/v1/ai/admin/usage/daily-summary")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<DailyUsageSummaryDto> getDailySummary(
            @RequestParam(value = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        DailyUsageSummaryDto summary = usageService.getDailySummary(date);
        return ResponseEntity.ok(summary);
    }

    /**
     * Retrieves administrative budget status and headroom limits.
     * Admin only.
     */
    @GetMapping("/api/v1/ai/admin/usage/budget-status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<BudgetStatusDto> getBudgetStatus() {
        BudgetStatusDto status = usageService.getBudgetStatus();
        return ResponseEntity.ok(status);
    }

    /**
     * Retrieves the calling customer's own usage summary.
     * Customer only; strictly derives userId from authenticated JWT subject.
     */
    @GetMapping("/api/v1/ai/usage/my-summary")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<UserUsageSummaryDto> getMySummary(
            Authentication authentication,
            @RequestParam(value = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        String userId = authentication != null ? authentication.getName() : "anonymous";
        UserUsageSummaryDto summary = usageService.getUserDailySummary(userId, date);
        return ResponseEntity.ok(summary);
    }
}
