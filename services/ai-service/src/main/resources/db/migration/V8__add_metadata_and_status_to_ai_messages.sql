-- ============================================================================
-- Flyway Migration V8: Add Generation Status and Metadata to AI Messages
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Batch 7.3.4)
-- ============================================================================

IF COL_LENGTH(N'dbo.ai_messages', N'status') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD status NVARCHAR(32) NOT NULL CONSTRAINT df_ai_messages_status DEFAULT 'COMPLETED';
END;

IF COL_LENGTH(N'dbo.ai_messages', N'provider') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD provider NVARCHAR(64) NULL;
END;

IF COL_LENGTH(N'dbo.ai_messages', N'model') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD model NVARCHAR(128) NULL;
END;

IF COL_LENGTH(N'dbo.ai_messages', N'prompt_tokens') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD prompt_tokens INT NULL;
END;

IF COL_LENGTH(N'dbo.ai_messages', N'completion_tokens') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD completion_tokens INT NULL;
END;

IF COL_LENGTH(N'dbo.ai_messages', N'total_tokens') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD total_tokens INT NULL;
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_messages') 
      AND name = N'idx_ai_messages_status'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_messages_status 
    ON dbo.ai_messages (status);
END;
