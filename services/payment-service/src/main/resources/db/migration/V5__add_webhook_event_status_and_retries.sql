IF OBJECT_ID(N'dbo.payment_webhook_events', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.payment_webhook_events for V5 payment migration.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD status VARCHAR(20) NOT NULL DEFAULT ''PROCESSED'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT df_payment_webhook_events_status DEFAULT ''PROCESSED'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''processed''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_webhook_events.status: expected ''PROCESSED''.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT df_payment_webhook_events_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_webhook_events.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'next_retry_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'next_retry_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.next_retry_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'next_retry_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT df_payment_webhook_events_next_retry_at DEFAULT CURRENT_TIMESTAMP FOR next_retry_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'next_retry_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_webhook_events.next_retry_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD last_error NVARCHAR(1000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'last_error' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 2000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.last_error: expected NVARCHAR(1000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'gateway_order_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD gateway_order_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'gateway_order_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.gateway_order_id: expected VARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'gateway_payment_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD gateway_payment_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'gateway_payment_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.gateway_payment_id: expected VARCHAR(64) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND name = N'idx_payment_webhook_events_status_next_retry')
BEGIN
    EXEC(N'CREATE INDEX idx_payment_webhook_events_status_next_retry ON dbo.payment_webhook_events(status, next_retry_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND i.name = N'idx_payment_webhook_events_status_next_retry' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,next_retry_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payment_webhook_events_status_next_retry on dbo.payment_webhook_events: expected (status, next_retry_at).', 1;
END;
