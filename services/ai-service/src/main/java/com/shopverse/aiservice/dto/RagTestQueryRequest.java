package com.shopverse.aiservice.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for administrator RAG retrieval diagnostic query.
 */
public record RagTestQueryRequest(
        @NotBlank(message = "Query text cannot be blank")
        String query
) {}
