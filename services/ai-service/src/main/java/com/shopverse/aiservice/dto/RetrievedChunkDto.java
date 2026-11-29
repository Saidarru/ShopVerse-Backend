package com.shopverse.aiservice.dto;

import java.util.Map;

/**
 * Diagnostic representation of an individual knowledge chunk retrieved from Qdrant vector store.
 */
public record RetrievedChunkDto(
        String chunkId,
        String title,
        String source,
        Double score,
        String text,
        Map<String, Object> metadata
) {}
