-- ============================================================================
-- Flyway Migration V8: Add Generation Status and Metadata to AI Messages (H2 In-Memory)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Batch 7.3.4)
-- ============================================================================

ALTER TABLE ai_messages ADD COLUMN status VARCHAR(32) DEFAULT 'COMPLETED' NOT NULL;
ALTER TABLE ai_messages ADD COLUMN provider VARCHAR(64);
ALTER TABLE ai_messages ADD COLUMN model VARCHAR(128);
ALTER TABLE ai_messages ADD COLUMN prompt_tokens INT;
ALTER TABLE ai_messages ADD COLUMN completion_tokens INT;
ALTER TABLE ai_messages ADD COLUMN total_tokens INT;

CREATE INDEX idx_ai_messages_status ON ai_messages(status);
