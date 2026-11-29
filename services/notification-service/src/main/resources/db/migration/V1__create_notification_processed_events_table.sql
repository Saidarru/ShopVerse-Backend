IF OBJECT_ID(N'dbo.notification_processed_events', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.notification_processed_events (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        event_id NVARCHAR(64) NOT NULL CONSTRAINT uq_notif_events_event_id UNIQUE,
        event_type NVARCHAR(50) NOT NULL,
        status NVARCHAR(32) NOT NULL DEFAULT 'PROCESSING',
        created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
        processed_at DATETIME2 NULL,
        last_error NVARCHAR(MAX) NULL
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'event_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.notification_processed_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.notification_processed_events: missing NOT NULL column event_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD event_id NVARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'event_id'
      AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 128 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.event_id: expected NVARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.notification_processed_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.notification_processed_events: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD event_type NVARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'event_type'
      AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 100 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.event_type: expected NVARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD status NVARCHAR(32) NOT NULL DEFAULT ''PROCESSING'';');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'status'
      AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 64 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.status: expected NVARCHAR(32) NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'status'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD CONSTRAINT df_notif_events_status DEFAULT ''PROCESSING'' FOR status;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'status'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'''processing'''
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.notification_processed_events.status: expected ''PROCESSING''.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'created_at'
      AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.created_at: expected DATETIME2 NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'created_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD CONSTRAINT df_notif_events_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'created_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.notification_processed_events.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'processed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD processed_at DATETIME2 NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'processed_at'
      AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.processed_at: expected DATETIME2 NULL.', 1;
END;

IF COL_LENGTH(N'dbo.notification_processed_events', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD last_error NVARCHAR(MAX) NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND c.name = N'last_error'
      AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.notification_processed_events.last_error: expected NVARCHAR(MAX) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD CONSTRAINT pk_notification_processed_events PRIMARY KEY (id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND kc.type = N'PK'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id'
)
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.notification_processed_events: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND name = N'uq_notif_events_event_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.notification_processed_events ADD CONSTRAINT uq_notif_events_event_id UNIQUE (event_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND kc.name = N'uq_notif_events_event_id' AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'event_id'
)
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_notif_events_event_id on dbo.notification_processed_events.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.notification_processed_events') AND name = N'idx_notif_events_status')
BEGIN
    EXEC(N'CREATE INDEX idx_notif_events_status ON dbo.notification_processed_events(status);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.notification_processed_events') AND i.name = N'idx_notif_events_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_notif_events_status on dbo.notification_processed_events: expected (status).', 1;
END;
