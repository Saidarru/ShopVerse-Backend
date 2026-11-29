package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ReportScheduleConfigDto;
import com.shopverse.aiservice.dto.UpdateReportScheduleRequest;
import com.shopverse.aiservice.model.ReportScheduleConfig;
import com.shopverse.aiservice.repository.ReportScheduleConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.ScheduledFuture;

/**
 * Service orchestrating dynamic administrative scheduling for AI operational reports.
 * Uses Spring's ThreadPoolTaskScheduler and CronTrigger without external Quartz dependency.
 */
@Service
public class DynamicReportSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(DynamicReportSchedulerService.class);
    private static final Long CONFIG_ID = 1L;

    private final ThreadPoolTaskScheduler taskScheduler;
    private final ReportScheduleConfigRepository configRepository;
    private final OperationalReportService reportService;

    private ScheduledFuture<?> scheduledFuture;
    private CronTrigger activeCronTrigger;

    public DynamicReportSchedulerService(
            ThreadPoolTaskScheduler taskScheduler,
            ReportScheduleConfigRepository configRepository,
            OperationalReportService reportService) {
        this.taskScheduler = taskScheduler;
        this.configRepository = configRepository;
        this.reportService = reportService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void initializeScheduler() {
        log.info("Initializing dynamic report scheduler from database configuration...");
        ReportScheduleConfig config = configRepository.findById(CONFIG_ID)
                .orElseGet(() -> {
                    ReportScheduleConfig defaultConfig = new ReportScheduleConfig(
                            CONFIG_ID, true, "DAILY", "08:00", "Asia/Kolkata", "FULL_PLATFORM", "SYSTEM"
                    );
                    return configRepository.save(defaultConfig);
                });

        applySchedule(config);
    }

    @Transactional
    public synchronized ReportScheduleConfigDto updateSchedule(UpdateReportScheduleRequest req, String adminUser) {
        log.info("Admin [{}] updating operational report schedule: frequency={}, time={}, tz={}, enabled={}, scope={}",
                adminUser, req.frequency(), req.scheduleTime(), req.timezone(), req.enabled(), req.scope());

        // Validate timezone
        try {
            ZoneId.of(req.timezone());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid timezone identifier: " + req.timezone());
        }

        ReportScheduleConfig config = configRepository.findById(CONFIG_ID)
                .orElseGet(() -> new ReportScheduleConfig(
                        CONFIG_ID, true, "DAILY", "08:00", "Asia/Kolkata", "FULL_PLATFORM", "SYSTEM"
                ));

        config.setEnabled(req.enabled());
        config.setFrequency(req.frequency().toUpperCase());
        config.setScheduleTime(req.scheduleTime());
        config.setTimezone(req.timezone());
        config.setScope(req.scope());
        config.setUpdatedBy(adminUser != null ? adminUser : "ROLE_ADMIN");

        ReportScheduleConfig saved = applySchedule(config);
        return ReportScheduleConfigDto.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public ReportScheduleConfigDto getSchedule() {
        ReportScheduleConfig config = configRepository.findById(CONFIG_ID)
                .orElseGet(() -> new ReportScheduleConfig(
                        CONFIG_ID, true, "DAILY", "08:00", "Asia/Kolkata", "FULL_PLATFORM", "SYSTEM"
                ));
        return ReportScheduleConfigDto.fromEntity(config);
    }

    private synchronized ReportScheduleConfig applySchedule(ReportScheduleConfig config) {
        // Cancel existing task if running
        if (scheduledFuture != null && !scheduledFuture.isCancelled()) {
            scheduledFuture.cancel(false);
            log.info("Cancelled previous operational report scheduled task.");
        }

        if (!config.isEnabled()) {
            log.info("Automated operational report schedule is DISABLED by administrator.");
            config.setNextRunAt(null);
            return configRepository.save(config);
        }

        try {
            ZoneId zoneId = ZoneId.of(config.getTimezone());
            String[] timeParts = config.getScheduleTime().split(":");
            int hour = Integer.parseInt(timeParts[0]);
            int minute = Integer.parseInt(timeParts[1]);

            // Construct cron expression: second minute hour day month day-of-week
            String cronExpr;
            if ("WEEKLY".equalsIgnoreCase(config.getFrequency())) {
                cronExpr = String.format("0 %d %d * * MON", minute, hour);
            } else {
                cronExpr = String.format("0 %d %d * * *", minute, hour);
            }

            activeCronTrigger = new CronTrigger(cronExpr, zoneId);
            Instant nextExecution = activeCronTrigger.nextExecution(new SimpleTriggerContext());
            config.setNextRunAt(nextExecution);

            scheduledFuture = taskScheduler.schedule(this::executeScheduledReportJob, activeCronTrigger);
            log.info("Successfully scheduled operational report with cron [{}] (zone: {}). Next run at: {}",
                    cronExpr, zoneId, nextExecution);

        } catch (Exception ex) {
            log.error("Failed to schedule operational report task: {}", ex.getMessage(), ex);
            config.setNextRunAt(null);
        }

        return configRepository.save(config);
    }

    private void executeScheduledReportJob() {
        log.info("Executing automated scheduled operational report job...");
        try {
            reportService.generateDailyReport("SYSTEM_SCHEDULER");

            // Update execution timestamps in schedule config
            configRepository.findById(CONFIG_ID).ifPresent(config -> {
                config.setLastRunAt(Instant.now());
                if (activeCronTrigger != null) {
                    Instant next = activeCronTrigger.nextExecution(new SimpleTriggerContext());
                    config.setNextRunAt(next);
                }
                configRepository.save(config);
            });
            log.info("Automated scheduled operational report job completed successfully.");
        } catch (Exception ex) {
            log.error("Error executing automated scheduled operational report: {}", ex.getMessage(), ex);
        }
    }
}
