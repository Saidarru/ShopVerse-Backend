package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.IngestionSummary;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.rag.ingestion.DocumentIngestionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AiIngestionController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class AiIngestionControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentIngestionService ingestionService;

    @Test
    @DisplayName("Should reject unauthenticated POST /api/v1/ai/admin/ingest with 401 Unauthorized")
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/admin/ingest"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should reject standard user (ROLE_USER) with 403 Forbidden")
    void userRoleRequest_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/ai/admin/ingest")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should allow administrator (ROLE_ADMIN) to trigger ingestion with 200 OK")
    void adminRoleRequest_returns200() throws Exception {
        when(ingestionService.ingestAll()).thenReturn(
                new IngestionSummary(5, 2, 0, 15, "Ingestion completed successfully.")
        );

        mockMvc.perform(post("/api/v1/ai/admin/ingest")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(5))
                .andExpect(jsonPath("$.skipped").value(2))
                .andExpect(jsonPath("$.failed").value(0))
                .andExpect(jsonPath("$.totalChunks").value(15));
    }
}
