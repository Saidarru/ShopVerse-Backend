-- ============================================================================
-- Flyway Migration V4: Add Agent Type to Conversations Table (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Dual-Agent Platform)
-- ============================================================================

ALTER TABLE ai_conversations
ADD COLUMN agent_type VARCHAR(32) DEFAULT 'CUSTOMER' NOT NULL;

CREATE INDEX idx_ai_conversations_user_agent_updated 
ON ai_conversations (user_id, agent_type, is_active, updated_at DESC);
