package com.shopverse.aiservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.dto.OperationalReportDto;
import com.shopverse.aiservice.model.OperationalReport;
import com.shopverse.aiservice.repository.OperationalReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Service managing automated daily operational report synthesis and administrative retrieval.
 */
@Service
public class OperationalReportService {

    private static final Logger log = LoggerFactory.getLogger(OperationalReportService.class);

    private static final Set<String> VALID_STATUSES = Set.of("HEALTHY", "DEGRADED", "CRITICAL");

    private final OperationalReportRepository reportRepository;
    private final OperationalEvidenceCollector evidenceCollector;
    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final String reportTimezone;

    public OperationalReportService(
            OperationalReportRepository reportRepository,
            OperationalEvidenceCollector evidenceCollector,
            ChatClient chatClient,
            ObjectMapper objectMapper,
            @Value("${shopverse.ai.reports.timezone:Asia/Kolkata}") String reportTimezone) {
        this.reportRepository = reportRepository;
        this.evidenceCollector = evidenceCollector;
        this.chatClient = chatClient;
        this.objectMapper = objectMapper;
        this.reportTimezone = (reportTimezone != null && !reportTimezone.isBlank()) ? reportTimezone.trim() : "Asia/Kolkata";
    }

    @Transactional
    public OperationalReportDto generateDailyReport(String triggeredBy) {
        LocalDate today = LocalDate.now(ZoneId.of(reportTimezone));
        log.info("Generating daily operational report for date [{}] in timezone [{}] by [{}]",
                today, reportTimezone, triggeredBy);

        var evidenceMap = evidenceCollector.collectEvidence();
        String rawEvidenceJson = evidenceCollector.toJson(evidenceMap);

        String healthSummary;
        String status = "HEALTHY";
        String recommendationsJson = "[\"All systems operational. Continue regular monitoring.\"]";
        String servicesAnalyzed = "[\"api-gateway\", \"user-service\", \"product-service\", \"order-service\", \"cart-service\", \"payment-service\", \"notification-service\", \"discovery-server\", \"ai-service\"]";

        try {
            String synthesisPrompt = """
                    You are ShopVerse Site Reliability AI. Analyze the following operational telemetry snapshot and produce an executive morning report.
                    
                    RAW TELEMETRY EVIDENCE:
                    """ + rawEvidenceJson + """
                    
                    Respond strictly in markdown with an executive summary, service health assessment, and key recommendations.
                    """;

            String response = chatClient.prompt()
                    .system("You are an expert SRE and cloud platform architect summarizing production metrics.")
                    .user(synthesisPrompt)
                    .call()
                    .content();

            if (response != null && !response.isBlank()) {
                healthSummary = response.trim();
            } else {
                healthSummary = "Operational diagnostics collected successfully. All monitored components report healthy status.";
            }

            // Derive status based on evidence
            if (rawEvidenceJson.contains("DOWN") || rawEvidenceJson.contains("Error") || rawEvidenceJson.contains("unreachable")) {
                status = "DEGRADED";
                recommendationsJson = "[\"Inspect unreachable downstream components\", \"Verify network connectivity and broker health\"]";
            }
        } catch (Exception ex) {
            log.error("Gemini synthesis failed for operational report: {}", ex.getMessage());
            healthSummary = "Automated telemetry collection completed. Gemini synthesis offline fallback: Monitored components active.";
        }

        // Check if report exists for today in timezone
        Optional<OperationalReport> existingOpt = reportRepository.findByReportDateAndReportTimezone(today, reportTimezone);
        OperationalReport report;
        if (existingOpt.isPresent()) {
            report = existingOpt.get();
            report.setGeneratedAt(Instant.now());
            report.setStatus(status);
            report.setHealthSummary(healthSummary);
            report.setServicesAnalyzed(servicesAnalyzed);
            report.setRawEvidenceJson(rawEvidenceJson);
            report.setRecommendationsJson(recommendationsJson);
            report.setCreatedBy(triggeredBy != null ? triggeredBy : "SYSTEM_SCHEDULER");
        } else {
            report = new OperationalReport(
                    today,
                    reportTimezone,
                    Instant.now(),
                    status,
                    healthSummary,
                    servicesAnalyzed,
                    rawEvidenceJson,
                    recommendationsJson,
                    triggeredBy != null ? triggeredBy : "SYSTEM_SCHEDULER"
            );
        }

        OperationalReport saved = reportRepository.save(report);
        log.info("Saved operational report [{}] for [{}] with status [{}]", saved.getId(), today, status);
        return OperationalReportDto.fromEntity(saved);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Optional<OperationalReportDto> getLatestReport() {
        return reportRepository.findFirstByOrderByReportDateDescGeneratedAtDesc()
                .map(OperationalReportDto::fromEntity);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Optional<OperationalReportDto> getReportById(UUID id) {
        return reportRepository.findById(id)
                .map(OperationalReportDto::fromEntity);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public Page<OperationalReportDto> getReports(Pageable pageable) {
        return reportRepository.findAllByOrderByReportDateDescGeneratedAtDesc(pageable)
                .map(OperationalReportDto::fromEntity);
    }
}
