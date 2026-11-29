-- ============================================================================
-- Flyway Migration V7: Allow CUSTOM_DOCUMENT in DocumentSource check constraint
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse RAG Administrator-Managed Documents)
-- ============================================================================

IF EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'chk_ai_ingested_documents_source'
)
BEGIN
    ALTER TABLE dbo.ai_ingested_documents DROP CONSTRAINT chk_ai_ingested_documents_source;
    ALTER TABLE dbo.ai_ingested_documents ADD CONSTRAINT chk_ai_ingested_documents_source 
        CHECK (document_source IN ('PRODUCT', 'POLICY', 'FAQ', 'CUSTOM_DOCUMENT'));
END;
