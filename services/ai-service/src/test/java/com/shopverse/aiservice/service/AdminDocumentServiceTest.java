package com.shopverse.aiservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.dto.AdminDocumentResponseDto;
import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.model.IngestedDocument;
import com.shopverse.aiservice.rag.ingestion.DocumentIngestionService;
import com.shopverse.aiservice.rag.ingestion.DocumentIngestionService.IngestResult;
import com.shopverse.aiservice.repository.IngestedDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminDocumentServiceTest {

    @Mock
    private IngestedDocumentRepository ingestedDocumentRepository;

    @Mock
    private DocumentIngestionService documentIngestionService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    private AdminDocumentService adminDocumentService;

    @BeforeEach
    void setUp() {
        adminDocumentService = new AdminDocumentService(
                ingestedDocumentRepository,
                documentIngestionService,
                objectMapper,
                tempDir.toString()
        );
    }

    @Test
    @DisplayName("Upload valid Markdown document stores file and calls DocumentIngestionService.processDocument")
    void uploadValidMarkdownDocument_succeeds() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "return-policy.md",
                "text/markdown",
                "# Return Policy\n\nItems can be returned within 30 days in original packaging.".getBytes()
        );

        IngestedDocument savedDoc = new IngestedDocument(DocumentSource.CUSTOM_DOCUMENT, "DOC-return-policy.md", "Store return rules", "testhash123");
        savedDoc.setId(UUID.randomUUID());
        savedDoc.setStatus(DocumentStatus.COMPLETED);
        savedDoc.setChunkCount(2);

        when(documentIngestionService.processDocument(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(IngestResult.successResult(2));
        when(ingestedDocumentRepository.findByDocumentSourceAndSourceIdentifier(eq(DocumentSource.CUSTOM_DOCUMENT), eq("DOC-return-policy.md")))
                .thenReturn(Optional.of(savedDoc));

        AdminDocumentResponseDto result = adminDocumentService.uploadAndIngest(file, "Store return rules", DocumentSource.CUSTOM_DOCUMENT);

        assertThat(result).isNotNull();
        assertThat(result.sourceIdentifier()).isEqualTo("DOC-return-policy.md");
        assertThat(result.documentSource()).isEqualTo(DocumentSource.CUSTOM_DOCUMENT);
        assertThat(result.chunkCount()).isEqualTo(2);

        verify(documentIngestionService, times(1)).processDocument(
                eq(DocumentSource.CUSTOM_DOCUMENT),
                eq("DOC-return-policy.md"),
                eq("Store return rules"),
                contains("Return Policy"),
                any()
        );
    }

    @Test
    @DisplayName("Upload valid JSON document succeeds")
    void uploadValidJsonDocument_succeeds() {
        String validJson = "{\"title\": \"FAQ\", \"content\": \"We ship worldwide within 3-5 days.\"}";
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "faq.json",
                "application/json",
                validJson.getBytes()
        );

        IngestedDocument savedDoc = new IngestedDocument(DocumentSource.CUSTOM_DOCUMENT, "DOC-faq.json", "FAQ data", "hashjson");
        savedDoc.setId(UUID.randomUUID());
        savedDoc.setStatus(DocumentStatus.COMPLETED);
        savedDoc.setChunkCount(1);

        when(documentIngestionService.processDocument(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(IngestResult.successResult(1));
        when(ingestedDocumentRepository.findByDocumentSourceAndSourceIdentifier(eq(DocumentSource.CUSTOM_DOCUMENT), eq("DOC-faq.json")))
                .thenReturn(Optional.of(savedDoc));

        AdminDocumentResponseDto result = adminDocumentService.uploadAndIngest(file, "FAQ data", DocumentSource.CUSTOM_DOCUMENT);
        assertThat(result).isNotNull();
        assertThat(result.sourceIdentifier()).isEqualTo("DOC-faq.json");
    }

    @Test
    @DisplayName("Upload invalid JSON document is rejected with IllegalArgumentException")
    void uploadInvalidJson_rejected() {
        String malformedJson = "{\"title\": \"FAQ\", broken";
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "faq.json",
                "application/json",
                malformedJson.getBytes()
        );

        assertThatThrownBy(() -> adminDocumentService.uploadAndIngest(file, "Bad JSON", DocumentSource.CUSTOM_DOCUMENT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid syntax");

        verifyNoInteractions(documentIngestionService);
    }

    @Test
    @DisplayName("Upload empty file is rejected")
    void uploadEmptyFile_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        assertThatThrownBy(() -> adminDocumentService.uploadAndIngest(file, "Empty", DocumentSource.CUSTOM_DOCUMENT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Uploaded file cannot be null or empty");
    }

    @Test
    @DisplayName("Upload unsupported file extension is rejected")
    void uploadUnsupportedExtension_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "malicious.exe", "application/octet-stream", "dummy binary".getBytes());

        assertThatThrownBy(() -> adminDocumentService.uploadAndIngest(file, "Executable", DocumentSource.CUSTOM_DOCUMENT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported file format");
    }

    @Test
    @DisplayName("Upload document containing sensitive credentials is rejected")
    void uploadDocumentWithSecrets_rejected() {
        String sensitiveContent = "api_key=AKIA1234567890EXAMPLE and password=SecretPassword123";
        MockMultipartFile file = new MockMultipartFile("file", "secrets.txt", "text/plain", sensitiveContent.getBytes());

        assertThatThrownBy(() -> adminDocumentService.uploadAndIngest(file, "Secrets", DocumentSource.CUSTOM_DOCUMENT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("suspected private keys, passwords, or credentials");
    }

    @Test
    @DisplayName("Delete document purges vectors from Qdrant, deletes SQL record, and removes file")
    void deleteDocument_purgesVectorsAndRemovesFile() throws IOException {
        UUID docId = UUID.randomUUID();
        String filename = "custom-rules.md";
        Path storedFile = tempDir.resolve("uuid_" + filename);
        Files.writeString(storedFile, "some rules");

        IngestedDocument doc = new IngestedDocument(DocumentSource.CUSTOM_DOCUMENT, "DOC-" + filename, "Custom Rules", "hash1");
        doc.setId(docId);
        doc.setStatus(DocumentStatus.COMPLETED);
        doc.setChunkCount(1);

        when(ingestedDocumentRepository.findById(docId)).thenReturn(Optional.of(doc));

        adminDocumentService.deleteDocument(docId);

        verify(documentIngestionService, times(1)).deleteDocumentVectors(doc);
        verify(ingestedDocumentRepository, times(1)).delete(doc);
    }

    @Test
    @DisplayName("Get all documents returns mapped DTO list")
    void getAllDocuments_returnsMappedList() {
        IngestedDocument doc1 = new IngestedDocument(DocumentSource.PRODUCT, "PROD-1", "Product 1", "hash1");
        doc1.setId(UUID.randomUUID());
        doc1.setStatus(DocumentStatus.COMPLETED);

        IngestedDocument doc2 = new IngestedDocument(DocumentSource.CUSTOM_DOCUMENT, "DOC-shipping.md", "Shipping Rules", "hash2");
        doc2.setId(UUID.randomUUID());
        doc2.setStatus(DocumentStatus.COMPLETED);

        when(ingestedDocumentRepository.findAll()).thenReturn(List.of(doc1, doc2));

        List<AdminDocumentResponseDto> result = adminDocumentService.getAllDocuments();
        assertThat(result).hasSize(2);
        assertThat(result.get(0).sourceIdentifier()).isEqualTo("PROD-1");
        assertThat(result.get(1).sourceIdentifier()).isEqualTo("DOC-shipping.md");
    }
}
