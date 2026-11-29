IF OBJECT_ID(N'dbo.payments', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.payments for V4 payment migration.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'version') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD version BIGINT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'version' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.version: expected BIGINT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'version')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_version DEFAULT 0 FOR version;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'version' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.version: expected 0.', 1;
END;
