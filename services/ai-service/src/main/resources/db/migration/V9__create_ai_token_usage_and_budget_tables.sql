-- ============================================================================
-- Flyway Migration V9: Create AI Token Usage Records Table
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Batch 7.3.5)
-- ============================================================================

IF OBJECT_ID(N'dbo.ai_token_usage', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_token_usage (
        id UNIQUEIDENTIFIER NOT NULL DEFAULT NEWSEQUENTIALID(),
        user_id NVARCHAR(255) NOT NULL,
        agent_type NVARCHAR(32) NOT NULL,
        conversation_id UNIQUEIDENTIFIER NULL,
        provider NVARCHAR(64) NOT NULL,
        model NVARCHAR(128) NOT NULL,
        prompt_tokens INT NULL,
        completion_tokens INT NULL,
        total_tokens INT NULL,
        estimated_cost DECIMAL(12, 6) NULL,
        currency NVARCHAR(8) NOT NULL DEFAULT 'USD',
        pricing_status NVARCHAR(32) NOT NULL DEFAULT 'CALCULATED',
        request_outcome NVARCHAR(32) NOT NULL DEFAULT 'SUCCESS',
        created_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        CONSTRAINT pk_ai_token_usage PRIMARY KEY CLUSTERED (id)
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') 
      AND name = N'idx_ai_token_usage_user_created'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_token_usage_user_created 
    ON dbo.ai_token_usage (user_id, created_at DESC);
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') 
      AND name = N'idx_ai_token_usage_created'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_token_usage_created 
    ON dbo.ai_token_usage (created_at DESC);
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') 
      AND name = N'idx_ai_token_usage_agent_created'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_token_usage_agent_created 
    ON dbo.ai_token_usage (agent_type, created_at DESC);
END;
