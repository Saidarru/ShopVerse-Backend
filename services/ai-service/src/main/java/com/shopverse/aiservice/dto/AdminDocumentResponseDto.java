package com.shopverse.aiservice.dto;

import com.shopverse.aiservice.model.DocumentSource;
import com.shopverse.aiservice.model.DocumentStatus;
import com.shopverse.aiservice.model.IngestedDocument;

import java.time.Instant;
import java.util.UUID;

/**
 * Data transfer object representing an ingested or managed knowledge document.
 * Excludes internal filesystem paths and sensitive server details.
 */
public record AdminDocumentResponseDto(
        UUID id,
        String sourceIdentifier,
        String title,
        DocumentSource documentSource,
        DocumentStatus status,
        int version,
        int chunkCount,
        String contentHash,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant lastProcessedAt
) {
    public static AdminDocumentResponseDto fromEntity(IngestedDocument doc) {
        return new AdminDocumentResponseDto(
                doc.getId(),
                doc.getSourceIdentifier(),
                doc.getTitle(),
                doc.getDocumentSource(),
                doc.getStatus(),
                doc.getVersion(),
                doc.getChunkCount(),
                doc.getContentHash(),
                doc.getErrorMessage(),
                doc.getCreatedAt(),
                doc.getUpdatedAt(),
                doc.getLastProcessedAt()
        );
    }
}
