package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.OperationalReportDto;
import com.shopverse.aiservice.dto.ReportScheduleConfigDto;
import com.shopverse.aiservice.dto.UpdateReportScheduleRequest;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.service.DynamicReportSchedulerService;
import com.shopverse.aiservice.service.OperationalReportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AdminReportController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class AdminReportControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OperationalReportService operationalReportService;

    @MockitoBean
    private DynamicReportSchedulerService dynamicReportSchedulerService;

    private OperationalReportDto createSampleReportDto() {
        return new OperationalReportDto(
                UUID.randomUUID(),
                LocalDate.of(2026, 11, 15),
                "Asia/Kolkata",
                Instant.now(),
                "HEALTHY",
                "All systems operational.",
                "[\"user-service\", \"order-service\"]",
                "{\"db\":\"UP\"}",
                "[\"Continue monitoring\"]",
                Instant.now(),
                "SYSTEM_SCHEDULER"
        );
    }

    @Test
    @DisplayName("Should return 401 Unauthorized when report endpoint lacks Bearer token")
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/ai/admin/reports/latest"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should return 403 Forbidden when caller possesses only ROLE_CUSTOMER")
    void customerRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/ai/admin/reports/latest")
                        .with(jwt().jwt(builder -> builder
                                .subject("customer-1")
                                .claim("roles", List.of("ROLE_CUSTOMER"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should return 200 OK with report details when caller possesses ROLE_ADMIN")
    void adminRole_returnsLatestReport() throws Exception {
        OperationalReportDto reportDto = createSampleReportDto();
        when(operationalReportService.getLatestReport()).thenReturn(Optional.of(reportDto));

        mockMvc.perform(get("/api/v1/ai/admin/reports/latest")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HEALTHY"))
                .andExpect(jsonPath("$.healthSummary").value("All systems operational."));
    }

    @Test
    @DisplayName("Should allow admin to manually trigger report generation")
    void adminRole_triggerGenerateReport_returns200() throws Exception {
        OperationalReportDto reportDto = createSampleReportDto();
        when(operationalReportService.generateDailyReport("admin-user")).thenReturn(reportDto);

        mockMvc.perform(post("/api/v1/ai/admin/reports/generate")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HEALTHY"));
    }

    @Test
    @DisplayName("Should return paginated report history for admin")
    void adminRole_getReportsPaginated_returns200() throws Exception {
        OperationalReportDto reportDto = createSampleReportDto();
        when(operationalReportService.getReports(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(reportDto)));

        mockMvc.perform(get("/api/v1/ai/admin/reports?page=0&size=10")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("HEALTHY"));
    }

    @Test
    @DisplayName("Should return report schedule configuration for admin")
    void adminRole_getSchedule_returns200() throws Exception {
        ReportScheduleConfigDto configDto = new ReportScheduleConfigDto(
                1L, true, "DAILY", "08:00", "Asia/Kolkata", "FULL_PLATFORM",
                null, Instant.now().plusSeconds(3600), Instant.now(), "SYSTEM"
        );
        when(dynamicReportSchedulerService.getSchedule()).thenReturn(configDto);

        mockMvc.perform(get("/api/v1/ai/admin/reports/schedule")
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.frequency").value("DAILY"))
                .andExpect(jsonPath("$.scheduleTime").value("08:00"))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"));
    }

    @Test
    @DisplayName("Should update report schedule configuration for admin")
    void adminRole_updateSchedule_returns200() throws Exception {
        ReportScheduleConfigDto updated = new ReportScheduleConfigDto(
                1L, true, "WEEKLY", "09:30", "Asia/Kolkata", "CORE_SERVICES",
                null, Instant.now().plusSeconds(7200), Instant.now(), "admin-user"
        );
        when(dynamicReportSchedulerService.updateSchedule(any(UpdateReportScheduleRequest.class), eq("admin-user")))
                .thenReturn(updated);

        String jsonBody = """
                {
                    "enabled": true,
                    "frequency": "WEEKLY",
                    "scheduleTime": "09:30",
                    "timezone": "Asia/Kolkata",
                    "scope": "CORE_SERVICES"
                }
                """;

        mockMvc.perform(put("/api/v1/ai/admin/reports/schedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody)
                        .with(jwt().jwt(builder -> builder
                                .subject("admin-user")
                                .claim("roles", List.of("ROLE_ADMIN"))
                        ).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.frequency").value("WEEKLY"))
                .andExpect(jsonPath("$.scheduleTime").value("09:30"))
                .andExpect(jsonPath("$.scope").value("CORE_SERVICES"));
    }
}
