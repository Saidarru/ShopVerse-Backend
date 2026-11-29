package com.shopverse.aiservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.dto.AdminDocumentResponseDto;
import com.shopverse.aiservice.dto.RagTestQueryResponse;
import com.shopverse.aiservice.dto.RetrievedChunkDto;
import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.model.IngestedDocument;
import com.shopverse.aiservice.rag.ingestion.DocumentIngestionService;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalResult;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalService;
import com.shopverse.aiservice.repository.IngestedDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Service managing administrator-uploaded knowledge documents.
 * Handles validation, filesystem isolation outside web root, UTF-8 parsing,
 * incremental ingestion into Qdrant/SQL Server, and safe vector deletion.
 */
@Service
public class AdminDocumentService {

    private static final Logger log = LoggerFactory.getLogger(AdminDocumentService.class);
    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5 MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("txt", "md", "json");

    private static final Pattern SECRET_PATTERN = Pattern.compile(
            "(?i)(-----BEGIN\\s+(RSA\\s+)?PRIVATE\\s+KEY-----|api[_-]?key\\s*[:=]\\s*[A-Za-z0-9_\\-]{16,}|password\\s*[:=]\\s*[^\\s,;]{8,})"
    );

    private final IngestedDocumentRepository documentRepository;
    private final DocumentIngestionService ingestionService;
    private final ObjectMapper objectMapper;
    private final Path storageDirectory;
    private final RagRetrievalService ragRetrievalService;
    private final ChatClient chatClient;

    @Autowired
    public AdminDocumentService(
            IngestedDocumentRepository documentRepository,
            DocumentIngestionService ingestionService,
            ObjectMapper objectMapper,
            @Value("${shopverse.ai.documents.storage-dir:data/knowledge/uploads}") String storageDir,
            @Autowired(required = false) RagRetrievalService ragRetrievalService,
            ObjectProvider<ChatClient> chatClientProvider) {
        this.documentRepository = documentRepository;
        this.ingestionService = ingestionService;
        this.objectMapper = objectMapper;
        this.storageDirectory = Paths.get(storageDir).toAbsolutePath().normalize();
        this.ragRetrievalService = ragRetrievalService;
        this.chatClient = chatClientProvider != null ? chatClientProvider.getIfAvailable() : null;
        initializeStorage();
    }

    public AdminDocumentService(
            IngestedDocumentRepository documentRepository,
            DocumentIngestionService ingestionService,
            ObjectMapper objectMapper,
            String storageDir) {
        this(documentRepository, ingestionService, objectMapper, storageDir, null, null);
    }

    private void initializeStorage() {
        try {
            Files.createDirectories(storageDirectory);
        } catch (IOException ex) {
            log.error("Failed to initialize document upload directory at [{}]: {}", storageDirectory, ex.getMessage());
        }
    }

    public List<AdminDocumentResponseDto> getAllDocuments() {
        return documentRepository.findAll().stream()
                .map(AdminDocumentResponseDto::fromEntity)
                .toList();
    }

    public AdminDocumentResponseDto getDocument(UUID id) {
        IngestedDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Document not found with ID: " + id));
        return AdminDocumentResponseDto.fromEntity(doc);
    }

    public AdminDocumentResponseDto uploadAndIngest(MultipartFile file, String title, DocumentSource source) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file cannot be null or empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("File size exceeds 5 MB limit (size: " + file.getSize() + " bytes).");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new IllegalArgumentException("Uploaded file must have a valid filename.");
        }

        String extension = getFileExtension(originalFilename).toLowerCase();
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Unsupported file format '." + extension + "'. Only .txt, .md, and .json files are supported.");
        }

        String sanitizedFilename = sanitizeFilename(originalFilename);
        String content;
        try {
            byte[] bytes = file.getBytes();
            content = new String(bytes, StandardCharsets.UTF_8);
            if (content.isBlank()) {
                throw new IllegalArgumentException("File contains only whitespace or is empty.");
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to read uploaded file contents as UTF-8 text.", ex);
        }

        if ("json".equals(extension)) {
            try {
                objectMapper.readTree(content);
            } catch (Exception ex) {
                throw new IllegalArgumentException("Uploaded JSON file has invalid syntax: " + ex.getMessage(), ex);
            }
        }

        if (SECRET_PATTERN.matcher(content).find()) {
            throw new IllegalArgumentException("File content contains suspected private keys, passwords, or credentials. Ingestion rejected for security.");
        }

        // Store file safely outside web root
        String storedFilename = UUID.randomUUID() + "_" + sanitizedFilename;
        Path targetPath = storageDirectory.resolve(storedFilename).normalize();
        if (!targetPath.startsWith(storageDirectory)) {
            throw new SecurityException("Path traversal attempt detected in filename.");
        }

        try {
            Files.writeString(targetPath, content, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            log.error("Failed to persist uploaded document to disk: {}", ex.getMessage());
            throw new IllegalStateException("Failed to store file on disk: " + ex.getMessage(), ex);
        }

        DocumentSource effectiveSource = (source != null) ? source : DocumentSource.CUSTOM_DOCUMENT;
        String effectiveTitle = (title != null && !title.isBlank()) ? title.trim() : sanitizedFilename;
        String sourceIdentifier = "DOC-" + sanitizedFilename;

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("category", "CustomDocument");
        metadata.put("filename", sanitizedFilename);
        metadata.put("format", extension);

        ingestionService.processDocument(
                effectiveSource,
                sourceIdentifier,
                effectiveTitle,
                content,
                metadata
        );

        IngestedDocument savedDoc = documentRepository.findByDocumentSourceAndSourceIdentifier(effectiveSource, sourceIdentifier)
                .orElseThrow(() -> new IllegalStateException("Failed to load persisted document record after ingestion."));

        return AdminDocumentResponseDto.fromEntity(savedDoc);
    }

    public AdminDocumentResponseDto reingestDocument(UUID id) {
        IngestedDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Document not found with ID: " + id));

        // Locate document file on disk or classpath
        String filename = doc.getSourceIdentifier().replaceFirst("^DOC-", "");
        Path filePath = findFileByPattern(filename);

        String content;
        if (filePath != null && Files.exists(filePath)) {
            try {
                content = Files.readString(filePath, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to read stored file for re-ingestion: " + ex.getMessage(), ex);
            }
        } else {
            throw new IllegalStateException("Original file for document [" + doc.getSourceIdentifier() + "] is not found on disk.");
        }

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("category", "CustomDocument");
        metadata.put("filename", filename);

        ingestionService.processDocument(
                doc.getDocumentSource(),
                doc.getSourceIdentifier(),
                doc.getTitle(),
                content,
                metadata
        );

        IngestedDocument updatedDoc = documentRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Document not found after re-ingestion."));

        return AdminDocumentResponseDto.fromEntity(updatedDoc);
    }

    @Transactional
    public void deleteDocument(UUID id) {
        IngestedDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Document not found with ID: " + id));

        log.info("Deleting document [{}:{}] and purging associated Qdrant vectors",
                doc.getDocumentSource(), doc.getSourceIdentifier());

        // 1. Purge all chunk vectors from Qdrant
        ingestionService.deleteDocumentVectors(doc);

        // 2. Delete file from disk if present
        String filename = doc.getSourceIdentifier().replaceFirst("^DOC-", "");
        Path filePath = findFileByPattern(filename);
        if (filePath != null && Files.exists(filePath)) {
            try {
                Files.deleteIfExists(filePath);
                log.info("Deleted stored document file from disk: [{}]", filePath.getFileName());
            } catch (IOException ex) {
                log.warn("Failed to delete document file [{}]: {}", filePath, ex.getMessage());
            }
        }

        // 3. Delete SQL Server tracking record
        documentRepository.delete(doc);
    }

    private Path findFileByPattern(String filename) {
        try (var stream = Files.list(storageDirectory)) {
            return stream.filter(p -> p.getFileName().toString().endsWith("_" + filename) || p.getFileName().toString().equals(filename))
                    .findFirst()
                    .orElse(null);
        } catch (IOException ex) {
            log.warn("Error scanning storage directory: {}", ex.getMessage());
            return null;
        }
    }

    private String getFileExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return (dot > 0 && dot < filename.length() - 1) ? filename.substring(dot + 1) : "";
    }

    private String sanitizeFilename(String filename) {
        String clean = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (clean.length() > 100) {
            String ext = getFileExtension(clean);
            clean = clean.substring(0, 95) + "." + ext;
        }
        return clean;
    }

    /**
     * Executes an administrative RAG similarity retrieval diagnostic query against Qdrant vector store.
     * Clearly isolates the retrieved semantic chunks from the synthesized AI answer.
     */
    public RagTestQueryResponse testRetrieval(String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Test retrieval query cannot be blank.");
        }
        if (ragRetrievalService == null) {
            return new RagTestQueryResponse(query, List.of(), "", List.of(), false,
                    "RagRetrievalService is not configured or unavailable.");
        }

        RagRetrievalResult retrievalResult = ragRetrievalService.retrieveContext(query.trim());

        List<RetrievedChunkDto> chunks = retrievalResult.documents() != null
                ? retrievalResult.documents().stream()
                        .map(doc -> new RetrievedChunkDto(
                                (String) doc.getMetadata().getOrDefault("chunkId", doc.getId()),
                                (String) doc.getMetadata().getOrDefault("title", "ShopVerse Knowledge"),
                                (String) doc.getMetadata().getOrDefault("documentSource", "GENERAL"),
                                doc.getScore(),
                                doc.getText(),
                                doc.getMetadata()
                        ))
                        .toList()
                : List.of();

        String generatedAnswer;
        if (retrievalResult.hasContext() && chatClient != null) {
            try {
                String systemPrompt = """
                        You are ShopVerse AI knowledge verification assistant.
                        Answer the administrator's test query strictly using the verified context below.
                        If the context does not contain the answer, say "Context does not provide sufficient information to answer this question."
                        Do not invent facts.

                        --- VERIFIED CONTEXT ---
                        """ + retrievalResult.formattedContext() + "\n--- END CONTEXT ---";
                generatedAnswer = chatClient.prompt()
                        .system(systemPrompt)
                        .user(query.trim())
                        .call()
                        .content();
            } catch (Exception ex) {
                log.warn("Failed to generate test AI answer: {}", ex.getMessage());
                generatedAnswer = "Error generating AI response: " + ex.getMessage();
            }
        } else if (!retrievalResult.hasContext()) {
            generatedAnswer = "No relevant knowledge base chunks found matching this query (similarity score below threshold).";
        } else {
            generatedAnswer = "ChatClient unavailable for test generation.";
        }

        return new RagTestQueryResponse(
                query.trim(),
                chunks,
                retrievalResult.formattedContext(),
                retrievalResult.sourceCitations(),
                retrievalResult.hasContext(),
                generatedAnswer
        );
    }
}
