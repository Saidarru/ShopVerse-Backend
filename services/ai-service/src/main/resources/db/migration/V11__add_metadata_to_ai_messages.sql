-- ============================================================================
-- Flyway Migration V11: Add metadata column to ai_messages table
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE
-- ============================================================================

IF COL_LENGTH(N'dbo.ai_messages', N'metadata') IS NULL
BEGIN
    ALTER TABLE dbo.ai_messages ADD metadata NVARCHAR(MAX) NULL;
END;
