-- ============================================================================
-- Flyway Migration V9: Create AI Token Usage Records Table (H2 In-Memory)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Batch 7.3.5)
-- ============================================================================

CREATE TABLE ai_token_usage (
    id UUID DEFAULT RANDOM_UUID() PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL,
    agent_type VARCHAR(32) NOT NULL,
    conversation_id UUID NULL,
    provider VARCHAR(64) NOT NULL,
    model VARCHAR(128) NOT NULL,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    total_tokens INT NULL,
    estimated_cost DECIMAL(12, 6) NULL,
    currency VARCHAR(8) DEFAULT 'USD' NOT NULL,
    pricing_status VARCHAR(32) DEFAULT 'CALCULATED' NOT NULL,
    request_outcome VARCHAR(32) DEFAULT 'SUCCESS' NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_ai_token_usage_user_created ON ai_token_usage (user_id, created_at DESC);
CREATE INDEX idx_ai_token_usage_created ON ai_token_usage (created_at DESC);
CREATE INDEX idx_ai_token_usage_agent_created ON ai_token_usage (agent_type, created_at DESC);
