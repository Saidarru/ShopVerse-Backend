-- ============================================================================
-- Flyway Migration V11: Add metadata column to ai_messages table (H2 In-Memory)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE
-- ============================================================================

ALTER TABLE ai_messages ADD COLUMN metadata NVARCHAR(MAX);
