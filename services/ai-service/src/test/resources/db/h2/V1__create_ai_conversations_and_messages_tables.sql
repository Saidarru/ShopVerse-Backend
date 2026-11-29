-- ============================================================================
-- Flyway Migration V1: Create AI Conversations and Messages Tables (H2 In-Memory)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 1)
-- ============================================================================

CREATE TABLE ai_conversations (
    id UUID NOT NULL PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL,
    title VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_ai_conversations_user_updated ON ai_conversations(user_id, is_active, updated_at DESC);

CREATE TABLE ai_messages (
    id UUID NOT NULL PRIMARY KEY,
    conversation_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL,
    content NVARCHAR(MAX) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ai_messages_conversation FOREIGN KEY (conversation_id)
        REFERENCES ai_conversations(id) ON DELETE CASCADE,
    CONSTRAINT chk_ai_messages_role CHECK (role IN ('user', 'assistant', 'system'))
);

CREATE INDEX idx_ai_messages_conv_created ON ai_messages(conversation_id, created_at ASC);
