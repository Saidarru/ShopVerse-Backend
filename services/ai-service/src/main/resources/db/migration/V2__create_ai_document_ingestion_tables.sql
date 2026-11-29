-- ============================================================================
-- Flyway Migration V2: Create AI Document Ingestion Tracking Tables
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 2 RAG)
-- ============================================================================

IF OBJECT_ID(N'dbo.ai_ingested_documents', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_ingested_documents (
        id UNIQUEIDENTIFIER NOT NULL DEFAULT NEWSEQUENTIALID(),
        document_source NVARCHAR(50) NOT NULL,
        source_identifier NVARCHAR(255) NOT NULL,
        title NVARCHAR(500) NULL,
        content_hash NVARCHAR(64) NOT NULL,
        version INT NOT NULL DEFAULT 1,
        status NVARCHAR(20) NOT NULL DEFAULT 'PENDING',
        chunk_count INT NOT NULL DEFAULT 0,
        last_ingested_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        last_processed_at DATETIME2(6) NULL,
        error_message NVARCHAR(1000) NULL,
        created_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        updated_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        CONSTRAINT pk_ai_ingested_documents PRIMARY KEY CLUSTERED (id),
        CONSTRAINT chk_ai_ingested_documents_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
        CONSTRAINT chk_ai_ingested_documents_source CHECK (document_source IN ('PRODUCT', 'POLICY', 'FAQ'))
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_ingested_documents') 
      AND name = N'idx_ai_ingested_docs_source_ident'
)
BEGIN
    CREATE UNIQUE NONCLUSTERED INDEX idx_ai_ingested_docs_source_ident 
    ON dbo.ai_ingested_documents (document_source, source_identifier);
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_ingested_documents') 
      AND name = N'idx_ai_ingested_docs_status_updated'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_ingested_docs_status_updated 
    ON dbo.ai_ingested_documents (status, updated_at DESC);
END;
