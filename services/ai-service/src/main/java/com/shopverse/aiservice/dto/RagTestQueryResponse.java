package com.shopverse.aiservice.dto;

import java.util.List;

/**
 * Diagnostic response for administrator RAG retrieval test, clearly separating
 * retrieved context chunks from synthesized AI model output.
 */
public record RagTestQueryResponse(
        String query,
        List<RetrievedChunkDto> chunks,
        String formattedContext,
        List<String> sourceCitations,
        boolean hasContext,
        String generatedAnswer
) {}
