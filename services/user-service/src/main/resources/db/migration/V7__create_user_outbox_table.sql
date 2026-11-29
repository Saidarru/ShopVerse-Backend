IF OBJECT_ID(N'dbo.user_outbox', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.user_outbox (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        event_id NVARCHAR(64) NOT NULL CONSTRAINT uq_user_outbox_event_id UNIQUE,
        event_type NVARCHAR(50) NOT NULL,
        aggregate_id NVARCHAR(50) NOT NULL,
        payload NVARCHAR(MAX) NOT NULL,
        correlation_id NVARCHAR(64) NULL,
        trace_id NVARCHAR(64) NULL,
        status NVARCHAR(32) NOT NULL DEFAULT 'PENDING',
        retry_count INT NOT NULL DEFAULT 0,
        next_attempt_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
        created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
        processed_at DATETIME2 NULL,
        last_error NVARCHAR(MAX) NULL
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'event_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.user_outbox: missing NOT NULL column event_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.user_outbox ADD event_id NVARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'event_id' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 128 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.event_id: expected NVARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.user_outbox: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.user_outbox ADD event_type NVARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'event_type' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.event_type: expected NVARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'aggregate_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.user_outbox: missing NOT NULL column aggregate_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.user_outbox ADD aggregate_id NVARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'aggregate_id' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.aggregate_id: expected NVARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'payload') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.user_outbox: missing NOT NULL column payload on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.user_outbox ADD payload NVARCHAR(MAX) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'payload' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.payload: expected NVARCHAR(MAX) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'correlation_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD correlation_id NVARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'correlation_id' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 128 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.correlation_id: expected NVARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'trace_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD trace_id NVARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'trace_id' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 128 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.trace_id: expected NVARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD status NVARCHAR(32) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'status' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.status: expected NVARCHAR(32) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT df_user_outbox_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') IN (N'''pending''', N'n''pending'''))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.user_outbox.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT df_user_outbox_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.user_outbox.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'next_attempt_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD next_attempt_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'next_attempt_at' AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.next_attempt_at: expected DATETIME2 NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'next_attempt_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT df_user_outbox_next_attempt_at DEFAULT CURRENT_TIMESTAMP FOR next_attempt_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'next_attempt_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.user_outbox.next_attempt_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.created_at: expected DATETIME2 NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT df_user_outbox_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.user_outbox.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'processed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD processed_at DATETIME2 NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'processed_at' AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.processed_at: expected DATETIME2 NULL.', 1;
END;

IF COL_LENGTH(N'dbo.user_outbox', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD last_error NVARCHAR(MAX) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.user_outbox') AND c.name = N'last_error' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.user_outbox.last_error: expected NVARCHAR(MAX) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT pk_user_outbox PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.user_outbox: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND name = N'uq_user_outbox_event_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.user_outbox ADD CONSTRAINT uq_user_outbox_event_id UNIQUE (event_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.user_outbox') AND kc.name = N'uq_user_outbox_event_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'event_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_user_outbox_event_id on dbo.user_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND name = N'idx_user_outbox_status_attempt')
BEGIN
    EXEC(N'CREATE INDEX idx_user_outbox_status_attempt ON dbo.user_outbox(status, next_attempt_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.user_outbox') AND i.name = N'idx_user_outbox_status_attempt' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,next_attempt_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_user_outbox_status_attempt on dbo.user_outbox: expected (status, next_attempt_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.user_outbox') AND name = N'idx_user_outbox_aggregate')
BEGIN
    EXEC(N'CREATE INDEX idx_user_outbox_aggregate ON dbo.user_outbox(aggregate_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.user_outbox') AND i.name = N'idx_user_outbox_aggregate' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'aggregate_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_user_outbox_aggregate on dbo.user_outbox: expected (aggregate_id).', 1;
END;
