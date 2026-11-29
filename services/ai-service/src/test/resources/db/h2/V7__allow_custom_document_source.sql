-- ============================================================================
-- Flyway Migration V7: Allow CUSTOM_DOCUMENT in DocumentSource check constraint
-- Target: H2 In-Memory Database (Test Profile)
-- Service: AI-SERVICE (ShopVerse RAG Administrator-Managed Documents)
-- ============================================================================

ALTER TABLE ai_ingested_documents DROP CONSTRAINT IF EXISTS chk_ai_ingested_documents_source;
ALTER TABLE ai_ingested_documents ADD CONSTRAINT chk_ai_ingested_documents_source 
    CHECK (document_source IN ('PRODUCT', 'POLICY', 'FAQ', 'CUSTOM_DOCUMENT'));
