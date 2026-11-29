-- ============================================================================
-- Flyway Migration V3: Alter Timestamp Columns to DATETIMEOFFSET(7)
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 2.5 Hardening)
-- Reason: Hibernate 6 expects datetimeoffset(7) (TIMESTAMP_UTC) for java.time.Instant
-- ============================================================================

-- 1. Drop dependent indexes referencing timestamp columns
IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_conversations') AND name = N'idx_ai_conversations_user_updated')
BEGIN
    DROP INDEX idx_ai_conversations_user_updated ON dbo.ai_conversations;
END;

IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_messages') AND name = N'idx_ai_messages_conv_created')
BEGIN
    DROP INDEX idx_ai_messages_conv_created ON dbo.ai_messages;
END;

IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_ingested_documents') AND name = N'idx_ai_ingested_docs_status_updated')
BEGIN
    DROP INDEX idx_ai_ingested_docs_status_updated ON dbo.ai_ingested_documents;
END;

-- 2. Drop existing default constraints on timestamp columns across AI tables
DECLARE @dropConstraintsSql NVARCHAR(MAX) = N'';

SELECT @dropConstraintsSql += N'ALTER TABLE ' + QUOTENAME(OBJECT_SCHEMA_NAME(parent_object_id)) + N'.' + QUOTENAME(OBJECT_NAME(parent_object_id))
                             + N' DROP CONSTRAINT ' + QUOTENAME(name) + N';' + CHAR(13)
FROM sys.default_constraints
WHERE parent_object_id IN (
    OBJECT_ID(N'dbo.ai_conversations'),
    OBJECT_ID(N'dbo.ai_messages'),
    OBJECT_ID(N'dbo.ai_ingested_documents')
)
AND parent_column_id IN (
    COLUMNPROPERTY(parent_object_id, 'created_at', 'ColumnId'),
    COLUMNPROPERTY(parent_object_id, 'updated_at', 'ColumnId'),
    COLUMNPROPERTY(parent_object_id, 'last_ingested_at', 'ColumnId')
);

IF @dropConstraintsSql <> N''
BEGIN
    EXEC sp_executesql @dropConstraintsSql;
END;

-- 3. Alter columns to DATETIMEOFFSET(7) to match Hibernate Instant mapping
ALTER TABLE dbo.ai_conversations ALTER COLUMN created_at DATETIMEOFFSET(7) NOT NULL;
ALTER TABLE dbo.ai_conversations ALTER COLUMN updated_at DATETIMEOFFSET(7) NOT NULL;

ALTER TABLE dbo.ai_messages ALTER COLUMN created_at DATETIMEOFFSET(7) NOT NULL;

ALTER TABLE dbo.ai_ingested_documents ALTER COLUMN last_ingested_at DATETIMEOFFSET(7) NOT NULL;
ALTER TABLE dbo.ai_ingested_documents ALTER COLUMN last_processed_at DATETIMEOFFSET(7) NULL;
ALTER TABLE dbo.ai_ingested_documents ALTER COLUMN created_at DATETIMEOFFSET(7) NOT NULL;
ALTER TABLE dbo.ai_ingested_documents ALTER COLUMN updated_at DATETIMEOFFSET(7) NOT NULL;

-- 4. Re-add explicit default constraints using SYSDATETIMEOFFSET()
ALTER TABLE dbo.ai_conversations ADD CONSTRAINT df_ai_conversations_created_at DEFAULT SYSDATETIMEOFFSET() FOR created_at;
ALTER TABLE dbo.ai_conversations ADD CONSTRAINT df_ai_conversations_updated_at DEFAULT SYSDATETIMEOFFSET() FOR updated_at;

ALTER TABLE dbo.ai_messages ADD CONSTRAINT df_ai_messages_created_at DEFAULT SYSDATETIMEOFFSET() FOR created_at;

ALTER TABLE dbo.ai_ingested_documents ADD CONSTRAINT df_ai_ingested_docs_last_ingested_at DEFAULT SYSDATETIMEOFFSET() FOR last_ingested_at;
ALTER TABLE dbo.ai_ingested_documents ADD CONSTRAINT df_ai_ingested_docs_created_at DEFAULT SYSDATETIMEOFFSET() FOR created_at;
ALTER TABLE dbo.ai_ingested_documents ADD CONSTRAINT df_ai_ingested_docs_updated_at DEFAULT SYSDATETIMEOFFSET() FOR updated_at;

-- 5. Re-create indexes
CREATE NONCLUSTERED INDEX idx_ai_conversations_user_updated 
ON dbo.ai_conversations (user_id, is_active, updated_at DESC);

CREATE NONCLUSTERED INDEX idx_ai_messages_conv_created 
ON dbo.ai_messages (conversation_id, created_at ASC);

CREATE NONCLUSTERED INDEX idx_ai_ingested_docs_status_updated 
ON dbo.ai_ingested_documents (status, updated_at DESC);
