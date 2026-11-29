package com.shopverse.aiservice.dto;

public record IngestionSummary(
        int processed,
        int skipped,
        int failed,
        int totalChunks,
        String message
) {}
