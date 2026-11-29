package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.dto.OperationalReportDto;
import com.shopverse.aiservice.dto.ReportScheduleConfigDto;
import com.shopverse.aiservice.dto.UpdateReportScheduleRequest;
import com.shopverse.aiservice.service.DynamicReportSchedulerService;
import com.shopverse.aiservice.service.OperationalReportService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Administrative controller exposing operational reports and diagnostic summaries.
 * Strictly requires verified ROLE_ADMIN authority.
 */
@RestController
@RequestMapping("/api/v1/ai/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportController {

    private static final Logger log = LoggerFactory.getLogger(AdminReportController.class);

    private final OperationalReportService operationalReportService;
    private final DynamicReportSchedulerService dynamicReportSchedulerService;

    /*
     * Previous constructor:
     * public AdminReportController(OperationalReportService operationalReportService) {
     *     this.operationalReportService = operationalReportService;
     * }
     *
     * Explanation:
     * In Batch 4, we inject DynamicReportSchedulerService to manage dynamic report generation
     * schedules configured by administrators, persisted in SQL Server.
     */
    public AdminReportController(
            OperationalReportService operationalReportService,
            DynamicReportSchedulerService dynamicReportSchedulerService) {
        this.operationalReportService = operationalReportService;
        this.dynamicReportSchedulerService = dynamicReportSchedulerService;
    }

    @GetMapping("/schedule")
    public ResponseEntity<ReportScheduleConfigDto> getSchedule() {
        log.info("Admin query: fetching operational report schedule configuration");
        return ResponseEntity.ok(dynamicReportSchedulerService.getSchedule());
    }

    @PutMapping("/schedule")
    public ResponseEntity<ReportScheduleConfigDto> updateSchedule(
            @Valid @RequestBody UpdateReportScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        String adminUser = (jwt != null && jwt.getSubject() != null) ? jwt.getSubject().trim() : "ADMIN_USER";
        log.info("Admin [{}] updating operational report schedule", adminUser);
        ReportScheduleConfigDto updated = dynamicReportSchedulerService.updateSchedule(request, adminUser);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/latest")
    public ResponseEntity<OperationalReportDto> getLatestReport() {
        log.info("Admin query: fetching latest operational report");
        return operationalReportService.getLatestReport()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<OperationalReportDto> getReportById(@PathVariable UUID id) {
        log.info("Admin query: fetching operational report by id [{}]", id);
        return operationalReportService.getReportById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping
    public ResponseEntity<Page<OperationalReportDto>> getReports(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        log.info("Admin query: fetching paginated operational reports (page={}, size={})", page, size);
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50));
        return ResponseEntity.ok(operationalReportService.getReports(pageable));
    }

    @PostMapping("/generate")
    public ResponseEntity<OperationalReportDto> generateReportNow(@AuthenticationPrincipal Jwt jwt) {
        String adminUser = (jwt != null && jwt.getSubject() != null) ? jwt.getSubject().trim() : "ADMIN_USER";
        log.info("Admin [{}] manually triggered operational report generation", adminUser);
        OperationalReportDto report = operationalReportService.generateDailyReport(adminUser);
        return ResponseEntity.ok(report);
    }
}
