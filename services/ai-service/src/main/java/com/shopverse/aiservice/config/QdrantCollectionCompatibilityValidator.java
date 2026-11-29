package com.shopverse.aiservice.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Validates embedding dimension compatibility at application startup to protect
 * the pre-indexed Qdrant vector collection ('shopverse-knowledge') from corruption.
 *
 * Invariant: The 'shopverse-knowledge' collection requires 768-dimensional embeddings.
 * Changing chat models or chat providers has zero effect on vector storage and does not trigger re-embedding.
 * Attempting to change embedding dimensions without an explicit re-indexing migration is rejected immediately.
 */
@Component
public class QdrantCollectionCompatibilityValidator {

    private static final Logger log = LoggerFactory.getLogger(QdrantCollectionCompatibilityValidator.class);

    public static final int REQUIRED_DIMENSIONS = 768;

    private final String collectionName;
    private final int configuredDimensions;

    public QdrantCollectionCompatibilityValidator(
            @Value("${spring.ai.vectorstore.qdrant.collection-name:shopverse-knowledge}") String collectionName,
            @Value("${ai.embedding.dimensions:${shopverse.gemini.embedding.dimensions:768}}") int configuredDimensions) {
        this.collectionName = collectionName != null && !collectionName.isBlank() ? collectionName : "shopverse-knowledge";
        this.configuredDimensions = configuredDimensions;
    }

    @PostConstruct
    public void validate() {
        validateCompatibility(this.configuredDimensions, this.collectionName);
    }

    /**
     * Enforces that configured embedding dimensions strictly match the expected Qdrant collection schema.
     */
    public void validateCompatibility(int dimensions, String collection) {
        if (dimensions != REQUIRED_DIMENSIONS) {
            String errorMsg = String.format(
                    "Embedding dimension mismatch: Qdrant collection '%s' requires %d dimensions, but configured ai.embedding.dimensions is %d. "
                            + "Changing embedding dimensions requires re-indexing the vector collection and is rejected to prevent vector corruption.",
                    collection, REQUIRED_DIMENSIONS, dimensions
            );
            log.error(errorMsg);
            throw new IllegalStateException(errorMsg);
        }
        log.info("Qdrant collection [{}] dimension compatibility verified ({} dimensions).", collection, dimensions);
    }

    public String getCollectionName() {
        return collectionName;
    }

    public int getConfiguredDimensions() {
        return configuredDimensions;
    }
}
