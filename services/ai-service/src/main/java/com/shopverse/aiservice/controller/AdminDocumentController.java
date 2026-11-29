package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.dto.AdminDocumentResponseDto;
import com.shopverse.aiservice.dto.RagTestQueryRequest;
import com.shopverse.aiservice.dto.RagTestQueryResponse;
import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.service.AdminDocumentService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Controller exposing administrative knowledge document management APIs.
 * Supports uploading, listing, viewing, re-ingesting, and deleting knowledge documents.
 * Protected by method-level and route-level ROLE_ADMIN authorization.
 */
@RestController
@RequestMapping("/api/v1/ai/admin/documents")
@PreAuthorize("hasRole('ADMIN')")
public class AdminDocumentController {

    private static final Logger log = LoggerFactory.getLogger(AdminDocumentController.class);
    private final AdminDocumentService adminDocumentService;

    public AdminDocumentController(AdminDocumentService adminDocumentService) {
        this.adminDocumentService = adminDocumentService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AdminDocumentResponseDto> uploadDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "source", required = false) DocumentSource source) {

        log.info("Admin uploading new knowledge document: filename='{}', title='{}', source={}",
                file.getOriginalFilename(), title, source);
        AdminDocumentResponseDto response = adminDocumentService.uploadAndIngest(file, title, source);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<AdminDocumentResponseDto>> listDocuments() {
        return ResponseEntity.ok(adminDocumentService.getAllDocuments());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminDocumentResponseDto> getDocumentById(@PathVariable UUID id) {
        return ResponseEntity.ok(adminDocumentService.getDocument(id));
    }

    @PostMapping("/{id}/reingest")
    public ResponseEntity<AdminDocumentResponseDto> reingestDocument(@PathVariable UUID id) {
        log.info("Admin triggered re-ingestion for document ID: [{}]", id);
        return ResponseEntity.ok(adminDocumentService.reingestDocument(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteDocument(@PathVariable UUID id) {
        log.info("Admin requested deletion of document ID: [{}]", id);
        adminDocumentService.deleteDocument(id);
        return ResponseEntity.ok(Map.of(
                "message", "Document and associated Qdrant vector chunks deleted successfully.",
                "documentId", id.toString()
        ));
    }

    @PostMapping("/test-retrieval")
    public ResponseEntity<RagTestQueryResponse> testRetrieval(
            @Valid @RequestBody RagTestQueryRequest request) {
        log.info("Admin testing knowledge retrieval for query: [{}]", request.query());
        RagTestQueryResponse response = adminDocumentService.testRetrieval(request.query());
        return ResponseEntity.ok(response);
    }
}
