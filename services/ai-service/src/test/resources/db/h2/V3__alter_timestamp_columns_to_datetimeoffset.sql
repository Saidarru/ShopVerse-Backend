-- ============================================================================
-- Flyway Migration V3: Alter Timestamp Columns to TIMESTAMP WITH TIME ZONE (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 2.5 Hardening)
-- ============================================================================

ALTER TABLE ai_conversations ALTER COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL;
ALTER TABLE ai_conversations ALTER COLUMN updated_at TIMESTAMP WITH TIME ZONE NOT NULL;

ALTER TABLE ai_messages ALTER COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL;

ALTER TABLE ai_ingested_documents ALTER COLUMN last_ingested_at TIMESTAMP WITH TIME ZONE NOT NULL;
ALTER TABLE ai_ingested_documents ALTER COLUMN last_processed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE ai_ingested_documents ALTER COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL;
ALTER TABLE ai_ingested_documents ALTER COLUMN updated_at TIMESTAMP WITH TIME ZONE NOT NULL;
