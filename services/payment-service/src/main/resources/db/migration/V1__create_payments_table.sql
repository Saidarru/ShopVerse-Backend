IF OBJECT_ID(N'dbo.payments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.payments (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        payment_id VARCHAR(64) NOT NULL,
        order_number VARCHAR(36) NOT NULL,
        user_id BIGINT NOT NULL,
        amount DECIMAL(12,2) NOT NULL,
        currency VARCHAR(3) NOT NULL DEFAULT 'USD',
        status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
        payment_method VARCHAR(50) NOT NULL DEFAULT 'MOCK_CARD',
        provider_transaction_id VARCHAR(64) NULL,
        idempotency_key VARCHAR(64) NOT NULL,
        failure_reason VARCHAR(255) NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_payments_payment_id UNIQUE (payment_id),
        CONSTRAINT uq_payments_order UNIQUE (order_number),
        CONSTRAINT uq_payments_idempotency UNIQUE (idempotency_key),
        CONSTRAINT ck_payments_amount CHECK (amount > 0),
        CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCESS', 'DECLINED', 'UNKNOWN', 'REFUNDED'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'payment_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payments: missing NOT NULL column payment_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payments ADD payment_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'payment_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.payment_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payments: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payments ADD order_number VARCHAR(36) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.order_number: expected VARCHAR(36) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payments: missing NOT NULL column user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payments ADD user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'user_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'amount') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payments: missing NOT NULL column amount on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payments ADD amount DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'amount' AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.amount: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'currency') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD currency VARCHAR(3) NOT NULL DEFAULT ''USD'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'currency' AND LOWER(ty.name) = N'varchar' AND c.max_length = 3 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.currency: expected VARCHAR(3) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'currency')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_currency DEFAULT ''USD'' FOR currency;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'currency' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''usd''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.currency: expected ''USD''.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD status VARCHAR(30) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.status: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'payment_method') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD payment_method VARCHAR(50) NOT NULL DEFAULT ''MOCK_CARD'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'payment_method' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.payment_method: expected VARCHAR(50) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'payment_method')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_payment_method DEFAULT ''MOCK_CARD'' FOR payment_method;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'payment_method' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''mock_card''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.payment_method: expected ''MOCK_CARD''.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'provider_transaction_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD provider_transaction_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'provider_transaction_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.provider_transaction_id: expected VARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'idempotency_key') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.payments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.payments: missing NOT NULL column idempotency_key on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.payments ADD idempotency_key VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'idempotency_key' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.idempotency_key: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'failure_reason') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD failure_reason VARCHAR(255) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'failure_reason' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.failure_reason: expected VARCHAR(255) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'updated_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT df_payments_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'updated_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.payments.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT pk_payments PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payments') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.payments: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'uq_payments_payment_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT uq_payments_payment_id UNIQUE (payment_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payments') AND kc.name = N'uq_payments_payment_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'payment_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_payments_payment_id on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'uq_payments_order')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT uq_payments_order UNIQUE (order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payments') AND kc.name = N'uq_payments_order' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_payments_order on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'uq_payments_idempotency')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT uq_payments_idempotency UNIQUE (idempotency_key);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.payments') AND kc.name = N'uq_payments_idempotency' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'idempotency_key')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_payments_idempotency on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'ck_payments_amount')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT ck_payments_amount CHECK (amount > 0);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID(N'dbo.payments') AND cc.name = N'ck_payments_amount' AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%amount%>%0%' AND cc.definition NOT LIKE N'%=%')
BEGIN
    THROW 50004, 'Incompatible check constraint ck_payments_amount on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.payments') AND name = N'ck_payments_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD CONSTRAINT ck_payments_status CHECK (status IN (''PENDING'', ''SUCCESS'', ''DECLINED'', ''UNKNOWN'', ''REFUNDED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.payments') AND cc.name = N'ck_payments_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''success''%'
      AND LOWER(cc.definition) LIKE N'%''declined''%'
      AND LOWER(cc.definition) LIKE N'%''unknown''%'
      AND LOWER(cc.definition) LIKE N'%''refunded''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) IN (10, 18)
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_payments_status on dbo.payments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_user_id')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_user_id ON dbo.payments(user_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_user_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_user_id on dbo.payments: expected (user_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_order_number')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_order_number ON dbo.payments(order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_order_number' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_order_number on dbo.payments: expected (order_number).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_status')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_status ON dbo.payments(status);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_status on dbo.payments: expected (status).', 1;
END;
