package com.shopverse.aiservice.scheduler;

import com.shopverse.aiservice.service.OperationalReportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Automated daily morning scheduler executing at 8:00 AM (Asia/Kolkata).
 * Generates and persists the daily AI operational report.
 */
@Component
@EnableScheduling
public class MorningReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(MorningReportScheduler.class);

    private final OperationalReportService operationalReportService;
    private final boolean schedulerEnabled;

    public MorningReportScheduler(
            OperationalReportService operationalReportService,
            @Value("${shopverse.ai.reports.scheduler.enabled:true}") boolean schedulerEnabled) {
        this.operationalReportService = operationalReportService;
        this.schedulerEnabled = schedulerEnabled;
    }

    /*
     * Previously:
     * @Scheduled(
     *         cron = "${shopverse.ai.reports.morning-cron:0 0 8 * * ?}",
     *         zone = "${shopverse.ai.reports.timezone:Asia/Kolkata}"
     * )
     *
     * Beginner-friendly explanation:
     * In Batch 4, static scheduling via @Scheduled is superseded by DynamicReportSchedulerService,
     * which dynamically schedules report generation using ThreadPoolTaskScheduler based on the
     * administrator's configurable schedule (persisted in SQL Server).
     */
    public void executeMorningReportGeneration() {
        if (!schedulerEnabled) {
            log.info("Morning operational report scheduler is disabled via configuration");
            return;
        }

        log.info("Scheduled morning operational report generation triggered");
        try {
            operationalReportService.generateDailyReport("SYSTEM_SCHEDULER");
            log.info("Scheduled morning operational report completed successfully");
        } catch (Exception ex) {
            log.error("Failed to generate scheduled morning operational report: {}", ex.getMessage(), ex);
        }
    }
}
