-- ============================================================================
-- Flyway Migration V1: Create AI Conversations and Messages Tables
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 1)
-- ============================================================================

IF OBJECT_ID(N'dbo.ai_conversations', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_conversations (
        id UNIQUEIDENTIFIER NOT NULL DEFAULT NEWSEQUENTIALID(),
        user_id NVARCHAR(255) NOT NULL,
        title NVARCHAR(500) NULL,
        created_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        updated_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        is_active BIT NOT NULL DEFAULT 1,
        CONSTRAINT pk_ai_conversations PRIMARY KEY CLUSTERED (id)
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_conversations') 
      AND name = N'idx_ai_conversations_user_updated'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_conversations_user_updated 
    ON dbo.ai_conversations (user_id, is_active, updated_at DESC);
END;

IF OBJECT_ID(N'dbo.ai_messages', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_messages (
        id UNIQUEIDENTIFIER NOT NULL DEFAULT NEWSEQUENTIALID(),
        conversation_id UNIQUEIDENTIFIER NOT NULL,
        role NVARCHAR(20) NOT NULL,
        content NVARCHAR(MAX) NOT NULL,
        created_at DATETIME2(6) NOT NULL DEFAULT GETUTCDATE(),
        CONSTRAINT pk_ai_messages PRIMARY KEY CLUSTERED (id),
        CONSTRAINT fk_ai_messages_conversation FOREIGN KEY (conversation_id)
            REFERENCES dbo.ai_conversations (id) ON DELETE CASCADE,
        CONSTRAINT chk_ai_messages_role CHECK (role IN ('user', 'assistant', 'system'))
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_messages') 
      AND name = N'idx_ai_messages_conv_created'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_messages_conv_created 
    ON dbo.ai_messages (conversation_id, created_at ASC);
END;
