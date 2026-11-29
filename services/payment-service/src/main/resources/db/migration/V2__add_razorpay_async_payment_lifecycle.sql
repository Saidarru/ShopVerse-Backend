IF OBJECT_ID(N'dbo.payments', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.payments for V2 payment migration.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'gateway_order_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD gateway_order_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'gateway_order_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.gateway_order_id: expected VARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'gateway_payment_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD gateway_payment_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'gateway_payment_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.gateway_payment_id: expected VARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'payment_deadline') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD payment_deadline DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'payment_deadline' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.payment_deadline: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'last_reconciled_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD last_reconciled_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'last_reconciled_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.last_reconciled_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'refund_transaction_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD refund_transaction_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'refund_transaction_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.refund_transaction_id: expected VARCHAR(64) NULL.', 1;
END;

IF EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.payments') AND cc.name = N'ck_payments_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''success''%'
      AND LOWER(cc.definition) LIKE N'%''declined''%'
      AND LOWER(cc.definition) LIKE N'%''unknown''%'
      AND LOWER(cc.definition) LIKE N'%''refunded''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 10
)
BEGIN
    EXEC(N'ALTER TABLE dbo.payments DROP CONSTRAINT ck_payments_status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'ck_payments_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT ck_payments_status CHECK (status IN (''CREATED'', ''PENDING'', ''SUCCESS'', ''DECLINED'', ''EXPIRED'', ''UNKNOWN'', ''REFUND_PENDING'', ''REFUNDED'', ''REFUND_FAILED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.payments') AND cc.name = N'ck_payments_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''created''%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''success''%'
      AND LOWER(cc.definition) LIKE N'%''declined''%'
      AND LOWER(cc.definition) LIKE N'%''expired''%'
      AND LOWER(cc.definition) LIKE N'%''unknown''%'
      AND LOWER(cc.definition) LIKE N'%''refund_pending''%'
      AND LOWER(cc.definition) LIKE N'%''refunded''%'
      AND LOWER(cc.definition) LIKE N'%''refund_failed''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 18
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_payments_status on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_gateway_order_id')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_gateway_order_id ON dbo.payments(gateway_order_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_gateway_order_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'gateway_order_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_gateway_order_id on dbo.payments: expected (gateway_order_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_payment_deadline')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_payment_deadline ON dbo.payments(payment_deadline);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_payment_deadline' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'payment_deadline')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_payment_deadline on dbo.payments: expected (payment_deadline).', 1;
END;

IF OBJECT_ID(N'dbo.payment_webhook_events', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_webhook_events (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        event_id VARCHAR(100) NOT NULL,
        event_type VARCHAR(100) NOT NULL,
        order_number VARCHAR(36) NULL,
        payload NVARCHAR(MAX) NULL,
        processed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_payment_webhook_events_event_id UNIQUE (event_id)
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'event_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payment_webhook_events: missing NOT NULL column event_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD event_id VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'event_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.event_id: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payment_webhook_events: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD event_type VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'event_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.event_type: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'order_number') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD order_number VARCHAR(36) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.order_number: expected VARCHAR(36) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'payload') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD payload NVARCHAR(MAX) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'payload' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.payload: expected NVARCHAR(MAX) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'processed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD processed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'processed_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.processed_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'processed_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT df_payment_webhook_events_processed_at DEFAULT CURRENT_TIMESTAMP FOR processed_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'processed_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_webhook_events.processed_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.payment_webhook_events', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_webhook_events.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT df_payment_webhook_events_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_webhook_events.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT pk_payment_webhook_events PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.payment_webhook_events: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND name = N'uq_payment_webhook_events_event_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_webhook_events ADD CONSTRAINT uq_payment_webhook_events_event_id UNIQUE (event_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND kc.name = N'uq_payment_webhook_events_event_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'event_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_payment_webhook_events_event_id on dbo.payment_webhook_events.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND name = N'idx_payment_webhook_events_order_number')
BEGIN
    EXEC(N'CREATE INDEX idx_payment_webhook_events_order_number ON dbo.payment_webhook_events(order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payment_webhook_events') AND i.name = N'idx_payment_webhook_events_order_number' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payment_webhook_events_order_number on dbo.payment_webhook_events: expected (order_number).', 1;
END;

IF OBJECT_ID(N'dbo.payment_outbox', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payment_outbox (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        aggregate_id VARCHAR(64) NOT NULL,
        event_type VARCHAR(50) NOT NULL,
        payload NVARCHAR(MAX) NOT NULL,
        status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
        retry_count INT NOT NULL DEFAULT 0,
        next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        last_error NVARCHAR(1000) NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        published_at DATETIME NULL,
        CONSTRAINT ck_payment_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'aggregate_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payment_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payment_outbox: missing NOT NULL column aggregate_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD aggregate_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'aggregate_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.aggregate_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payment_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payment_outbox: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD event_type VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'event_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.event_type: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'payload') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payment_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payment_outbox: missing NOT NULL column payload on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD payload NVARCHAR(MAX) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'payload' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.payload: expected NVARCHAR(MAX) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD status VARCHAR(20) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT df_payment_outbox_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_outbox.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT df_payment_outbox_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_outbox.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'next_retry_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'next_retry_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.next_retry_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'next_retry_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT df_payment_outbox_next_retry_at DEFAULT CURRENT_TIMESTAMP FOR next_retry_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'next_retry_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_outbox.next_retry_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD last_error NVARCHAR(1000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'last_error' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 2000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.last_error: expected NVARCHAR(1000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT df_payment_outbox_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payment_outbox.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.payment_outbox', N'published_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD published_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payment_outbox') AND c.name = N'published_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payment_outbox.published_at: expected DATETIME NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT pk_payment_outbox PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.payment_outbox: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND name = N'ck_payment_outbox_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payment_outbox ADD CONSTRAINT ck_payment_outbox_status CHECK (status IN (''PENDING'', ''PROCESSING'', ''SENT'', ''FAILED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.payment_outbox') AND cc.name = N'ck_payment_outbox_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''processing''%'
      AND LOWER(cc.definition) LIKE N'%''sent''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 8
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_payment_outbox_status on dbo.payment_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payment_outbox') AND name = N'idx_payment_outbox_status_next_retry')
BEGIN
    EXEC(N'CREATE INDEX idx_payment_outbox_status_next_retry ON dbo.payment_outbox(status, next_retry_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payment_outbox') AND i.name = N'idx_payment_outbox_status_next_retry' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,next_retry_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payment_outbox_status_next_retry on dbo.payment_outbox: expected (status, next_retry_at).', 1;
END;
