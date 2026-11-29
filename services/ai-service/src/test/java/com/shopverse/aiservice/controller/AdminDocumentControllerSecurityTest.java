package com.shopverse.aiservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.config.RsaPublicKeyConfig;
import com.shopverse.aiservice.config.SecurityConfig;
import com.shopverse.aiservice.dto.AdminDocumentResponseDto;
import com.shopverse.aiservice.dto.RagTestQueryResponse;
import com.shopverse.aiservice.dto.RetrievedChunkDto;
import com.shopverse.aiservice.exception.GlobalExceptionHandler;
import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.service.AdminDocumentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AdminDocumentController.class, GlobalExceptionHandler.class})
@Import({SecurityConfig.class, RsaPublicKeyConfig.class})
@ActiveProfiles("test")
class AdminDocumentControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AdminDocumentService adminDocumentService;

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents without authentication returns 401 Unauthorized")
    void uploadDocument_unauthenticated_returns401() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "policy.txt", "text/plain", "hello".getBytes());

        mockMvc.perform(multipart("/api/v1/ai/admin/documents").file(file))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents with ROLE_CUSTOMER returns 403 Forbidden")
    void uploadDocument_customerRole_returns403() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "policy.txt", "text/plain", "hello".getBytes());

        mockMvc.perform(multipart("/api/v1/ai/admin/documents")
                        .file(file)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents with ROLE_ADMIN returns 201 Created")
    void uploadDocument_adminRole_returns201() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "policy.txt", "text/plain", "hello".getBytes());
        UUID docId = UUID.randomUUID();

        AdminDocumentResponseDto dto = new AdminDocumentResponseDto(
                docId,
                "DOC-policy.txt",
                "Return Policy",
                DocumentSource.CUSTOM_DOCUMENT,
                DocumentStatus.COMPLETED,
                1,
                2,
                "hash123",
                null,
                Instant.now(),
                Instant.now(),
                Instant.now()
        );

        when(adminDocumentService.uploadAndIngest(any(), any(), any())).thenReturn(dto);

        mockMvc.perform(multipart("/api/v1/ai/admin/documents")
                        .file(file)
                        .param("title", "Return Policy")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(docId.toString()))
                .andExpect(jsonPath("$.sourceIdentifier").value("DOC-policy.txt"));
    }

    @Test
    @DisplayName("GET /api/v1/ai/admin/documents with ROLE_CUSTOMER returns 403 Forbidden")
    void listDocuments_customerRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/ai/admin/documents")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/v1/ai/admin/documents with ROLE_ADMIN returns 200 OK")
    void listDocuments_adminRole_returns200() throws Exception {
        when(adminDocumentService.getAllDocuments()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/ai/admin/documents")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("DELETE /api/v1/ai/admin/documents/{id} with ROLE_ADMIN returns 200 OK")
    void deleteDocument_adminRole_returns200() throws Exception {
        UUID docId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/ai/admin/documents/" + docId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Document and associated Qdrant vector chunks deleted successfully."));
    }

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents/test-retrieval without authentication returns 401")
    void testRetrieval_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/admin/documents/test-retrieval")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"What is the return policy?\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents/test-retrieval with ROLE_CUSTOMER returns 403 Forbidden")
    void testRetrieval_customerRole_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/ai/admin/documents/test-retrieval")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"What is the return policy?\"}")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/ai/admin/documents/test-retrieval with ROLE_ADMIN returns 200 OK with retrieval result")
    void testRetrieval_adminRole_returns200() throws Exception {
        RagTestQueryResponse responseDto = new RagTestQueryResponse(
                "What is the return policy?",
                List.of(new RetrievedChunkDto("DOC-policy.txt#v1#chunk-0", "Return Policy", "POLICY", 0.88, "Items can be returned in 30 days.", java.util.Map.of())),
                "[1] Return Policy:\nItems can be returned in 30 days.",
                List.of("Return Policy"),
                true,
                "You have 30 days to return an item."
        );
        when(adminDocumentService.testRetrieval("What is the return policy?")).thenReturn(responseDto);

        mockMvc.perform(post("/api/v1/ai/admin/documents/test-retrieval")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"What is the return policy?\"}")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("What is the return policy?"))
                .andExpect(jsonPath("$.hasContext").value(true))
                .andExpect(jsonPath("$.chunks[0].chunkId").value("DOC-policy.txt#v1#chunk-0"))
                .andExpect(jsonPath("$.chunks[0].score").value(0.88))
                .andExpect(jsonPath("$.generatedAnswer").value("You have 30 days to return an item."));
    }
}
