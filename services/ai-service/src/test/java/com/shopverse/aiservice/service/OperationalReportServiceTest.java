package com.shopverse.aiservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.dto.OperationalReportDto;
import com.shopverse.aiservice.model.OperationalReport;
import com.shopverse.aiservice.repository.OperationalReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OperationalReportServiceTest {

    @Mock
    private OperationalReportRepository reportRepository;

    @Mock
    private OperationalEvidenceCollector evidenceCollector;

    @Mock
    private ChatClient chatClient;

    private ObjectMapper objectMapper;
    private OperationalReportService reportService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        reportService = new OperationalReportService(
                reportRepository,
                evidenceCollector,
                chatClient,
                objectMapper,
                "Asia/Kolkata"
        );
    }

    @Test
    @DisplayName("Should collect evidence, synthesize summary, and persist report")
    void generateDailyReport_collectsEvidenceAndSaves() {
        Map<String, Object> evidence = Map.of(
                "actuatorOverall", "Application Health Status: UP",
                "databaseHealth", "SQL Server connection verified. Latency: 2ms."
        );
        when(evidenceCollector.collectEvidence()).thenReturn(evidence);
        when(evidenceCollector.toJson(evidence)).thenReturn("{\"actuatorOverall\":\"UP\"}");

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.content()).thenReturn("### Morning Operational Summary\nAll services operating smoothly.");

        when(reportRepository.findByReportDateAndReportTimezone(any(LocalDate.class), anyString()))
                .thenReturn(Optional.empty());
        when(reportRepository.save(any(OperationalReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        OperationalReportDto dto = reportService.generateDailyReport("SYSTEM_SCHEDULER");

        assertThat(dto).isNotNull();
        assertThat(dto.status()).isEqualTo("HEALTHY");
        assertThat(dto.healthSummary()).contains("Morning Operational Summary");
        assertThat(dto.createdBy()).isEqualTo("SYSTEM_SCHEDULER");

        verify(reportRepository).save(any(OperationalReport.class));
    }

    @Test
    @DisplayName("Should detect degraded status when evidence contains error or down indicators")
    void generateDailyReport_degradedStatusOnEvidenceFailure() {
        Map<String, Object> evidence = Map.of(
                "actuatorOverall", "Application Health Status: DOWN",
                "kafkaCluster", "Kafka Broker Status: DOWN"
        );
        when(evidenceCollector.collectEvidence()).thenReturn(evidence);
        when(evidenceCollector.toJson(evidence)).thenReturn("{\"actuatorOverall\":\"DOWN\",\"kafka\":\"DOWN\"}");

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.content()).thenReturn("Kafka broker is down. Action required.");

        when(reportRepository.findByReportDateAndReportTimezone(any(LocalDate.class), anyString()))
                .thenReturn(Optional.empty());
        when(reportRepository.save(any(OperationalReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        OperationalReportDto dto = reportService.generateDailyReport("ADMIN_USER");

        assertThat(dto.status()).isEqualTo("DEGRADED");
        assertThat(dto.recommendationsJson()).contains("Inspect unreachable downstream components");
    }
}
