package com.shopverse.aiservice.scheduler;

import com.shopverse.aiservice.service.OperationalReportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MorningReportSchedulerTest {

    @Mock
    private OperationalReportService operationalReportService;

    @Test
    @DisplayName("Should invoke report generation when scheduler is enabled")
    void executeMorningReportGeneration_enabled_invokesService() {
        MorningReportScheduler scheduler = new MorningReportScheduler(operationalReportService, true);

        scheduler.executeMorningReportGeneration();

        verify(operationalReportService).generateDailyReport("SYSTEM_SCHEDULER");
    }

    @Test
    @DisplayName("Should skip report generation when scheduler is disabled")
    void executeMorningReportGeneration_disabled_skipsExecution() {
        MorningReportScheduler scheduler = new MorningReportScheduler(operationalReportService, false);

        scheduler.executeMorningReportGeneration();

        verify(operationalReportService, never()).generateDailyReport("SYSTEM_SCHEDULER");
    }
}
