-- ============================================================================
-- Flyway Migration V4: Add Agent Type to Conversations Table
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Dual-Agent Platform)
-- Reason: Strictly partition conversation sessions between Customer Assistant
--         and Admin Operations Agent.
-- ============================================================================

IF COL_LENGTH('dbo.ai_conversations', 'agent_type') IS NULL
BEGIN
    ALTER TABLE dbo.ai_conversations
    ADD agent_type NVARCHAR(32) NOT NULL 
        CONSTRAINT df_ai_conversations_agent_type DEFAULT 'CUSTOMER';
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_conversations') 
      AND name = N'idx_ai_conversations_user_agent_updated'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_conversations_user_agent_updated 
    ON dbo.ai_conversations (user_id, agent_type, is_active, updated_at DESC);
END;
