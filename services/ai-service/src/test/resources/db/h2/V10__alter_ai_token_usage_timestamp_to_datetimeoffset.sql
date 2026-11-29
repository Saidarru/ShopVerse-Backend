-- ============================================================================
-- Flyway Migration V10: Alter AI Token Usage Timestamp Column to TIMESTAMP WITH TIME ZONE (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Hardening)
-- ============================================================================

ALTER TABLE ai_token_usage ALTER COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL;
