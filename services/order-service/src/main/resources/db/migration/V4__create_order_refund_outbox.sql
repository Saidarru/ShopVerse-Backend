IF OBJECT_ID(N'dbo.order_refund_outbox', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.order_refund_outbox (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        order_number VARCHAR(36) NOT NULL,
        payment_id VARCHAR(64) NOT NULL,
        refund_idempotency_key VARCHAR(100) NOT NULL,
        amount DECIMAL(12,2) NOT NULL,
        currency VARCHAR(3) NOT NULL DEFAULT 'USD',
        reason VARCHAR(255) NULL,
        status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
        retry_count INT NOT NULL DEFAULT 0,
        next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        processed_at DATETIME NULL,
        last_error VARCHAR(1000) NULL,
        CONSTRAINT uq_order_refund_outbox_key UNIQUE (refund_idempotency_key),
        CONSTRAINT ck_order_refund_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_refund_outbox: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD order_number VARCHAR(36) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.order_number: expected VARCHAR(36) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'payment_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_refund_outbox: missing NOT NULL column payment_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD payment_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'payment_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.payment_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'refund_idempotency_key') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_refund_outbox: missing NOT NULL column refund_idempotency_key on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD refund_idempotency_key VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'refund_idempotency_key' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.refund_idempotency_key: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'amount') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_refund_outbox: missing NOT NULL column amount on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD amount DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'amount' AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.amount: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'currency') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD currency VARCHAR(3) NOT NULL DEFAULT ''USD'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'currency' AND LOWER(ty.name) = N'varchar' AND c.max_length = 3 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.currency: expected VARCHAR(3) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'currency')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT df_order_refund_outbox_currency DEFAULT ''USD'' FOR currency;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'currency' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''usd''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_refund_outbox.currency: expected ''USD''.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'reason') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD reason VARCHAR(255) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'reason' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.reason: expected VARCHAR(255) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD status VARCHAR(20) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT df_order_refund_outbox_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_refund_outbox.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT df_order_refund_outbox_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_refund_outbox.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'next_retry_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'next_retry_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.next_retry_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'next_retry_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT df_order_refund_outbox_next_retry_at DEFAULT CURRENT_TIMESTAMP FOR next_retry_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'next_retry_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_refund_outbox.next_retry_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT df_order_refund_outbox_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_refund_outbox.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'processed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD processed_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'processed_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.processed_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_refund_outbox', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD last_error VARCHAR(1000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND c.name = N'last_error' AND LOWER(ty.name) = N'varchar' AND c.max_length = 1000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_refund_outbox.last_error: expected VARCHAR(1000) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT pk_order_refund_outbox PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.order_refund_outbox: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND name = N'uq_order_refund_outbox_key')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT uq_order_refund_outbox_key UNIQUE (refund_idempotency_key);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND kc.name = N'uq_order_refund_outbox_key' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'refund_idempotency_key')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_order_refund_outbox_key on dbo.order_refund_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND name = N'ck_order_refund_outbox_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_refund_outbox ADD CONSTRAINT ck_order_refund_outbox_status CHECK (status IN (''PENDING'', ''PROCESSING'', ''SENT'', ''FAILED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND cc.name = N'ck_order_refund_outbox_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''processing''%'
      AND LOWER(cc.definition) LIKE N'%''sent''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 8
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_refund_outbox_status on dbo.order_refund_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND name = N'idx_order_refund_outbox_poll')
BEGIN
    EXEC(N'CREATE INDEX idx_order_refund_outbox_poll ON dbo.order_refund_outbox(status, next_retry_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND i.name = N'idx_order_refund_outbox_poll' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,next_retry_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_refund_outbox_poll on dbo.order_refund_outbox: expected (status, next_retry_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND name = N'idx_order_refund_outbox_order')
BEGIN
    EXEC(N'CREATE INDEX idx_order_refund_outbox_order ON dbo.order_refund_outbox(order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_refund_outbox') AND i.name = N'idx_order_refund_outbox_order' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_refund_outbox_order on dbo.order_refund_outbox: expected (order_number).', 1;
END;
