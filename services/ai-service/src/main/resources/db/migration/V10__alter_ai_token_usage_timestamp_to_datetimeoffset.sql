-- ============================================================================
-- Flyway Migration V10: Alter AI Token Usage Timestamp Column to DATETIMEOFFSET(7)
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse Phase 7.3 Hardening)
-- Reason: Hibernate 6/7 expects datetimeoffset(7) for java.time.Instant with ddl-auto=validate
-- ============================================================================

-- 1. Drop dependent indexes referencing created_at
IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') AND name = N'idx_ai_token_usage_created')
BEGIN
    DROP INDEX idx_ai_token_usage_created ON dbo.ai_token_usage;
END;

IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') AND name = N'idx_ai_token_usage_user_created')
BEGIN
    DROP INDEX idx_ai_token_usage_user_created ON dbo.ai_token_usage;
END;

IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.ai_token_usage') AND name = N'idx_ai_token_usage_agent_created')
BEGIN
    DROP INDEX idx_ai_token_usage_agent_created ON dbo.ai_token_usage;
END;

-- 2. Drop existing default constraint on created_at
DECLARE @dropConstraintSql NVARCHAR(MAX) = N'';
SELECT @dropConstraintSql += N'ALTER TABLE dbo.ai_token_usage DROP CONSTRAINT ' + QUOTENAME(name) + N';'
FROM sys.default_constraints
WHERE parent_object_id = OBJECT_ID(N'dbo.ai_token_usage')
  AND parent_column_id = COLUMNPROPERTY(OBJECT_ID(N'dbo.ai_token_usage'), 'created_at', 'ColumnId');

IF @dropConstraintSql <> N''
BEGIN
    EXEC sp_executesql @dropConstraintSql;
END;

-- 3. Alter column to DATETIMEOFFSET(7) to match Hibernate Instant mapping
ALTER TABLE dbo.ai_token_usage ALTER COLUMN created_at DATETIMEOFFSET(7) NOT NULL;

-- 4. Re-add default constraint with SYSDATETIMEOFFSET()
ALTER TABLE dbo.ai_token_usage ADD CONSTRAINT df_ai_token_usage_created_at DEFAULT SYSDATETIMEOFFSET() FOR created_at;

-- 5. Recreate indexes
CREATE NONCLUSTERED INDEX idx_ai_token_usage_user_created 
ON dbo.ai_token_usage (user_id, created_at DESC);

CREATE NONCLUSTERED INDEX idx_ai_token_usage_created 
ON dbo.ai_token_usage (created_at DESC);

CREATE NONCLUSTERED INDEX idx_ai_token_usage_agent_created 
ON dbo.ai_token_usage (agent_type, created_at DESC);
