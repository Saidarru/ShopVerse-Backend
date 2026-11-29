package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.dto.IngestionSummary;
import com.shopverse.aiservice.rag.ingestion.DocumentIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exposing controlled, administrative RAG ingestion operations.
 * Requires administrator privileges (ROLE_ADMIN).
 */
@RestController
@RequestMapping("/api/v1/ai/admin")
public class AiIngestionController {

    private static final Logger log = LoggerFactory.getLogger(AiIngestionController.class);

    private final DocumentIngestionService ingestionService;

    public AiIngestionController(DocumentIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/ingest")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<IngestionSummary> triggerIngestion() {
        log.info("Administrator triggered on-demand RAG knowledge ingestion cycle");
        IngestionSummary summary = ingestionService.ingestAll();
        return ResponseEntity.ok(summary);
    }
}
