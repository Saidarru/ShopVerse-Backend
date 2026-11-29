-- ============================================================================
-- Flyway Migration V2: Create AI Document Ingestion Tracking Tables (H2 In-Memory)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 2 RAG)
-- ============================================================================

CREATE TABLE ai_ingested_documents (
    id UUID NOT NULL PRIMARY KEY,
    document_source VARCHAR(50) NOT NULL,
    source_identifier VARCHAR(255) NOT NULL,
    title VARCHAR(500),
    content_hash VARCHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    chunk_count INT NOT NULL DEFAULT 0,
    last_ingested_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_processed_at TIMESTAMP,
    error_message VARCHAR(1000),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_ai_ingested_documents_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
    CONSTRAINT chk_ai_ingested_documents_source CHECK (document_source IN ('PRODUCT', 'POLICY', 'FAQ'))
);

CREATE UNIQUE INDEX idx_ai_ingested_docs_source_ident ON ai_ingested_documents (document_source, source_identifier);
CREATE INDEX idx_ai_ingested_docs_status_updated ON ai_ingested_documents (status, updated_at DESC);
