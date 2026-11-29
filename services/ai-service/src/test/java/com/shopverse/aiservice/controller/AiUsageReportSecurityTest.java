package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.DailyUsageSummaryDto;
import com.shopverse.aiservice.dto.UserUsageSummaryDto;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.service.AiUsageService;
import com.shopverse.aiservice.web.AiUsageReportController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AiUsageReportController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class AiUsageReportSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiUsageService aiUsageService;

    @Test
    @DisplayName("Unauthenticated request to /api/v1/ai/usage/my-summary returns 401 Unauthorized")
    void unauthenticatedMySummary_rejectedWith401() throws Exception {
        mockMvc.perform(get("/api/v1/ai/usage/my-summary"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Authenticated customer can access their own summary via /api/v1/ai/usage/my-summary")
    void authenticatedCustomer_mySummary_success200() throws Exception {
        String userId = "customer-99";
        UserUsageSummaryDto summary = new UserUsageSummaryDto(
                userId, LocalDate.now(), 5, 2800L, 97200L, 100000L
        );
        when(aiUsageService.getUserDailySummary(eq(userId), any())).thenReturn(summary);

        mockMvc.perform(get("/api/v1/ai/usage/my-summary")
                        .with(jwt().jwt(builder -> builder.subject(userId).claim("role", "ROLE_CUSTOMER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.totalTokens").value(2800));
    }

    @Test
    @DisplayName("Unauthenticated request to /api/v1/ai/admin/usage/daily-summary returns 401 Unauthorized")
    void unauthenticatedAdminDailySummary_rejectedWith401() throws Exception {
        mockMvc.perform(get("/api/v1/ai/admin/usage/daily-summary"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Customer role accessing /api/v1/ai/admin/usage/daily-summary is rejected with 403 Forbidden")
    void customerRole_accessingAdminSummary_rejectedWith403() throws Exception {
        mockMvc.perform(get("/api/v1/ai/admin/usage/daily-summary")
                        .with(jwt().jwt(builder -> builder.subject("customer-1").claim("role", "ROLE_CUSTOMER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin role accessing /api/v1/ai/admin/usage/daily-summary succeeds with 200 OK")
    void adminRole_accessingAdminSummary_success200() throws Exception {
        DailyUsageSummaryDto summary = new DailyUsageSummaryDto(
                LocalDate.now(), 10, 14000L, 10000L, 4000L,
                new BigDecimal("0.012000"), "USD", Map.of(), Map.of(), Map.of()
        );
        when(aiUsageService.getDailySummary(any())).thenReturn(summary);

        mockMvc.perform(get("/api/v1/ai/admin/usage/daily-summary")
                        .with(jwt().jwt(builder -> builder.subject("admin-1").claim("role", "ROLE_ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(10))
                .andExpect(jsonPath("$.totalTokens").value(14000));
    }
}
