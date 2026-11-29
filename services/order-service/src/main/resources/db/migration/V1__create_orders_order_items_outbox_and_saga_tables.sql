IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.orders (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        order_number VARCHAR(36) NOT NULL,
        idempotency_key VARCHAR(64) NOT NULL,
        request_fingerprint VARCHAR(64) NOT NULL,
        user_id BIGINT NOT NULL,
        customer_email VARCHAR(150) NOT NULL,
        status VARCHAR(30) NOT NULL DEFAULT 'PENDING_PAYMENT',
        total_amount DECIMAL(12,2) NOT NULL,
        currency VARCHAR(3) NOT NULL DEFAULT 'USD',
        shipping_address VARCHAR(500) NOT NULL,
        billing_address VARCHAR(500) NOT NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        modified_by VARCHAR(100) NOT NULL DEFAULT 'SYSTEM',
        CONSTRAINT uq_orders_order_number UNIQUE (order_number),
        CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key),
        CONSTRAINT ck_orders_total_amount CHECK (total_amount >= 0),
        CONSTRAINT ck_orders_status CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLATION_PENDING', 'CANCELLED'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD order_number VARCHAR(36) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.order_number: expected VARCHAR(36) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'idempotency_key') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column idempotency_key on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD idempotency_key VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'idempotency_key' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.idempotency_key: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'request_fingerprint') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column request_fingerprint on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD request_fingerprint VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'request_fingerprint' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.request_fingerprint: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'user_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'customer_email') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column customer_email on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD customer_email VARCHAR(150) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'customer_email' AND LOWER(ty.name) = N'varchar' AND c.max_length = 150 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.customer_email: expected VARCHAR(150) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD status VARCHAR(30) NOT NULL DEFAULT ''PENDING_PAYMENT'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.status: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT df_orders_status DEFAULT ''PENDING_PAYMENT'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending_payment''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.orders.status: expected ''PENDING_PAYMENT''.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'total_amount') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column total_amount on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD total_amount DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'total_amount' AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.total_amount: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'currency') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD currency VARCHAR(3) NOT NULL DEFAULT ''USD'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'currency' AND LOWER(ty.name) = N'varchar' AND c.max_length = 3 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.currency: expected VARCHAR(3) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'currency')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT df_orders_currency DEFAULT ''USD'' FOR currency;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'currency' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''usd''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.orders.currency: expected ''USD''.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'shipping_address') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column shipping_address on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD shipping_address VARCHAR(500) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'shipping_address' AND LOWER(ty.name) = N'varchar' AND c.max_length = 500 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.shipping_address: expected VARCHAR(500) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'billing_address') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.orders') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.orders: missing NOT NULL column billing_address on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.orders ADD billing_address VARCHAR(500) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'billing_address' AND LOWER(ty.name) = N'varchar' AND c.max_length = 500 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.billing_address: expected VARCHAR(500) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT df_orders_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.orders.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'updated_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT df_orders_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'updated_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.orders.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'modified_by') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD modified_by VARCHAR(100) NOT NULL DEFAULT ''SYSTEM'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'modified_by' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.modified_by: expected VARCHAR(100) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'modified_by')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT df_orders_modified_by DEFAULT ''SYSTEM'' FOR modified_by;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'modified_by' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''system''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.orders.modified_by: expected ''SYSTEM''.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.orders') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT pk_orders PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.orders') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.orders: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.orders') AND name = N'uq_orders_order_number')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT uq_orders_order_number UNIQUE (order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.orders') AND kc.name = N'uq_orders_order_number' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_orders_order_number on dbo.orders.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.orders') AND name = N'uq_orders_user_idempotency')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.orders') AND kc.name = N'uq_orders_user_idempotency' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id,idempotency_key')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_orders_user_idempotency on dbo.orders.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.orders') AND name = N'ck_orders_total_amount')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT ck_orders_total_amount CHECK (total_amount >= 0);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID(N'dbo.orders') AND cc.name = N'ck_orders_total_amount' AND REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N''), N'(', N''), N')', N''), N' ', N'') LIKE N'%total_amount>=0%')
BEGIN
    THROW 50004, 'Incompatible check constraint ck_orders_total_amount on dbo.orders.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.orders') AND name = N'ck_orders_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD CONSTRAINT ck_orders_status CHECK (status IN (''PENDING_PAYMENT'', ''CONFIRMED'', ''PROCESSING'', ''SHIPPED'', ''DELIVERED'', ''CANCELLATION_PENDING'', ''CANCELLED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.orders') AND cc.name = N'ck_orders_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending_payment''%'
      AND LOWER(cc.definition) LIKE N'%''confirmed''%'
      AND LOWER(cc.definition) LIKE N'%''processing''%'
      AND LOWER(cc.definition) LIKE N'%''shipped''%'
      AND LOWER(cc.definition) LIKE N'%''delivered''%'
      AND LOWER(cc.definition) LIKE N'%''cancellation_pending''%'
      AND LOWER(cc.definition) LIKE N'%''cancelled''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 14
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_orders_status on dbo.orders.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_user_id')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_user_id ON dbo.orders(user_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_user_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_user_id on dbo.orders: expected (user_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_status')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_status ON dbo.orders(status);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_status on dbo.orders: expected (status).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_created_at')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_created_at ON dbo.orders(created_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_created_at' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'created_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_created_at on dbo.orders: expected (created_at).', 1;
END;

IF OBJECT_ID(N'dbo.order_items', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.order_items (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        order_id BIGINT NOT NULL,
        reservation_id VARCHAR(64) NOT NULL,
        product_id BIGINT NOT NULL,
        product_name VARCHAR(150) NOT NULL,
        sku VARCHAR(100) NOT NULL,
        unit_price DECIMAL(12,2) NOT NULL,
        quantity INT NOT NULL,
        line_total DECIMAL(12,2) NOT NULL,
        CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE,
        CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
        CONSTRAINT ck_order_items_unit_price CHECK (unit_price >= 0),
        CONSTRAINT ck_order_items_line_total CHECK (line_total >= 0)
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'order_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column order_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD order_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'order_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.order_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'reservation_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column reservation_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD reservation_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'reservation_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.reservation_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'product_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column product_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD product_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'product_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.product_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'product_name') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column product_name on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD product_name VARCHAR(150) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'product_name' AND LOWER(ty.name) = N'varchar' AND c.max_length = 150 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.product_name: expected VARCHAR(150) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'sku') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column sku on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD sku VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'sku' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.sku: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'unit_price') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column unit_price on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD unit_price DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'unit_price' AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.unit_price: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'quantity') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column quantity on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD quantity INT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'quantity' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.quantity: expected INT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_items', N'line_total') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_items: missing NOT NULL column line_total on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_items ADD line_total DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_items') AND c.name = N'line_total' AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_items.line_total: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_items') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_items ADD CONSTRAINT pk_order_items PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_items') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.order_items: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.order_items') AND name = N'fk_order_items_order')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_items ADD CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys fk
    JOIN sys.foreign_key_columns fkc ON fk.object_id = fkc.constraint_object_id
    JOIN sys.columns pc ON fkc.parent_object_id = pc.object_id AND fkc.parent_column_id = pc.column_id
    JOIN sys.columns rc ON fkc.referenced_object_id = rc.object_id AND fkc.referenced_column_id = rc.column_id
    WHERE fk.parent_object_id = OBJECT_ID(N'dbo.order_items') AND fk.name = N'fk_order_items_order'
      AND fk.referenced_object_id = OBJECT_ID(N'dbo.orders') AND pc.name = N'order_id' AND rc.name = N'id' AND fk.delete_referential_action = 1
)
BEGIN
    THROW 50005, 'Incompatible foreign key fk_order_items_order on dbo.order_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_items') AND name = N'ck_order_items_quantity')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_items ADD CONSTRAINT ck_order_items_quantity CHECK (quantity > 0);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_items') AND cc.name = N'ck_order_items_quantity' AND REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N''), N'(', N''), N')', N''), N' ', N'') LIKE N'%quantity>0%' AND cc.definition NOT LIKE N'%=%')
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_items_quantity on dbo.order_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_items') AND name = N'ck_order_items_unit_price')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_items ADD CONSTRAINT ck_order_items_unit_price CHECK (unit_price >= 0);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_items') AND cc.name = N'ck_order_items_unit_price' AND REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N''), N'(', N''), N')', N''), N' ', N'') LIKE N'%unit_price>=0%')
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_items_unit_price on dbo.order_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_items') AND name = N'ck_order_items_line_total')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_items ADD CONSTRAINT ck_order_items_line_total CHECK (line_total >= 0);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints cc WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_items') AND cc.name = N'ck_order_items_line_total' AND REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N''), N'(', N''), N')', N''), N' ', N'') LIKE N'%line_total>=0%')
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_items_line_total on dbo.order_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'idx_order_items_order_id')
BEGIN
    EXEC(N'CREATE INDEX idx_order_items_order_id ON dbo.order_items(order_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_items') AND i.name = N'idx_order_items_order_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_items_order_id on dbo.order_items: expected (order_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'idx_order_items_product_id')
BEGIN
    EXEC(N'CREATE INDEX idx_order_items_product_id ON dbo.order_items(product_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_items') AND i.name = N'idx_order_items_product_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'product_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_items_product_id on dbo.order_items: expected (product_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_items') AND name = N'idx_order_items_reservation_id')
BEGIN
    EXEC(N'CREATE INDEX idx_order_items_reservation_id ON dbo.order_items(reservation_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_items') AND i.name = N'idx_order_items_reservation_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'reservation_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_items_reservation_id on dbo.order_items: expected (reservation_id).', 1;
END;

IF OBJECT_ID(N'dbo.order_sagas', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.order_sagas (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        saga_id VARCHAR(64) NOT NULL,
        order_number VARCHAR(36) NOT NULL,
        user_id BIGINT NOT NULL,
        idempotency_key VARCHAR(64) NOT NULL,
        request_fingerprint VARCHAR(64) NOT NULL,
        state VARCHAR(30) NOT NULL DEFAULT 'STARTED',
        payload NVARCHAR(MAX) NOT NULL,
        retry_count INT NOT NULL DEFAULT 0,
        last_error NVARCHAR(1000) NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_order_sagas_saga_id UNIQUE (saga_id),
        CONSTRAINT ck_order_sagas_state CHECK (state IN ('STARTED', 'RESERVING', 'RESERVED', 'ORDER_PERSISTED', 'CONFIRMING', 'COMPLETED', 'COMPENSATING', 'COMPENSATED', 'COMPENSATION_FAILED', 'FAILED', 'MANUAL_INTERVENTION'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'saga_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column saga_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD saga_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'saga_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.saga_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD order_number VARCHAR(36) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.order_number: expected VARCHAR(36) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'user_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'idempotency_key') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column idempotency_key on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD idempotency_key VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'idempotency_key' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.idempotency_key: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'request_fingerprint') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column request_fingerprint on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD request_fingerprint VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'request_fingerprint' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.request_fingerprint: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'state') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD state VARCHAR(30) NOT NULL DEFAULT ''STARTED'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'state' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.state: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'state')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT df_order_sagas_state DEFAULT ''STARTED'' FOR state;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'state' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''started''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_sagas.state: expected ''STARTED''.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'payload') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_sagas: missing NOT NULL column payload on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_sagas ADD payload NVARCHAR(MAX) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'payload' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.payload: expected NVARCHAR(MAX) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT df_order_sagas_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_sagas.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD last_error NVARCHAR(1000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'last_error' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 2000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.last_error: expected NVARCHAR(1000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT df_order_sagas_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_sagas.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'updated_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT df_order_sagas_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'updated_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_sagas.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT pk_order_sagas PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.order_sagas: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'uq_order_sagas_saga_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT uq_order_sagas_saga_id UNIQUE (saga_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND kc.name = N'uq_order_sagas_saga_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'saga_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_order_sagas_saga_id on dbo.order_sagas.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'ck_order_sagas_state')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT ck_order_sagas_state CHECK (state IN (''STARTED'', ''RESERVING'', ''RESERVED'', ''ORDER_PERSISTED'', ''CONFIRMING'', ''COMPLETED'', ''COMPENSATING'', ''COMPENSATED'', ''COMPENSATION_FAILED'', ''FAILED'', ''MANUAL_INTERVENTION''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND cc.name = N'ck_order_sagas_state'
      AND LOWER(cc.definition) LIKE N'%state%'
      AND LOWER(cc.definition) LIKE N'%''started''%'
      AND LOWER(cc.definition) LIKE N'%''reserving''%'
      AND LOWER(cc.definition) LIKE N'%''reserved''%'
      AND LOWER(cc.definition) LIKE N'%''order_persisted''%'
      AND LOWER(cc.definition) LIKE N'%''confirming''%'
      AND LOWER(cc.definition) LIKE N'%''completed''%'
      AND LOWER(cc.definition) LIKE N'%''compensating''%'
      AND LOWER(cc.definition) LIKE N'%''compensated''%'
      AND LOWER(cc.definition) LIKE N'%''compensation_failed''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND LOWER(cc.definition) LIKE N'%''manual_intervention''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) IN (22, 24)
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_sagas_state on dbo.order_sagas.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'idx_order_sagas_state_updated')
BEGIN
    EXEC(N'CREATE INDEX idx_order_sagas_state_updated ON dbo.order_sagas(state, updated_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_sagas') AND i.name = N'idx_order_sagas_state_updated' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'state,updated_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_sagas_state_updated on dbo.order_sagas: expected (state, updated_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'idx_order_sagas_user_id')
BEGIN
    EXEC(N'CREATE INDEX idx_order_sagas_user_id ON dbo.order_sagas(user_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_sagas') AND i.name = N'idx_order_sagas_user_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_sagas_user_id on dbo.order_sagas: expected (user_id).', 1;
END;

IF OBJECT_ID(N'dbo.order_outbox', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.order_outbox (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        event_id VARCHAR(64) NOT NULL,
        event_type VARCHAR(50) NOT NULL,
        aggregate_id VARCHAR(50) NOT NULL,
        payload NVARCHAR(MAX) NOT NULL,
        status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
        retry_count INT NOT NULL DEFAULT 0,
        next_attempt_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        last_error NVARCHAR(1000) NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        processed_at DATETIME NULL,
        CONSTRAINT uq_order_outbox_event_id UNIQUE (event_id),
        CONSTRAINT ck_order_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'event_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_outbox: missing NOT NULL column event_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_outbox ADD event_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'event_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.event_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_outbox: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_outbox ADD event_type VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'event_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.event_type: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'aggregate_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_outbox: missing NOT NULL column aggregate_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_outbox ADD aggregate_id VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'aggregate_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.aggregate_id: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'payload') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.order_outbox') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.order_outbox: missing NOT NULL column payload on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.order_outbox ADD payload NVARCHAR(MAX) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'payload' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.payload: expected NVARCHAR(MAX) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD status VARCHAR(20) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT df_order_outbox_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_outbox.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'retry_count') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD retry_count INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'retry_count' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.retry_count: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'retry_count')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT df_order_outbox_retry_count DEFAULT 0 FOR retry_count;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'retry_count' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_outbox.retry_count: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'next_attempt_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD next_attempt_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'next_attempt_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.next_attempt_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'next_attempt_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT df_order_outbox_next_attempt_at DEFAULT CURRENT_TIMESTAMP FOR next_attempt_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'next_attempt_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_outbox.next_attempt_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'last_error') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD last_error NVARCHAR(1000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'last_error' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 2000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.last_error: expected NVARCHAR(1000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT df_order_outbox_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.order_outbox.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.order_outbox', N'processed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD processed_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_outbox') AND c.name = N'processed_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_outbox.processed_at: expected DATETIME NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT pk_order_outbox PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.order_outbox: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND name = N'uq_order_outbox_event_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT uq_order_outbox_event_id UNIQUE (event_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND kc.name = N'uq_order_outbox_event_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'event_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_order_outbox_event_id on dbo.order_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND name = N'ck_order_outbox_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_outbox ADD CONSTRAINT ck_order_outbox_status CHECK (status IN (''PENDING'', ''PROCESSING'', ''SENT'', ''FAILED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_outbox') AND cc.name = N'ck_order_outbox_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''processing''%'
      AND LOWER(cc.definition) LIKE N'%''sent''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 8
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_outbox_status on dbo.order_outbox.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_outbox') AND name = N'idx_order_outbox_status_next_attempt')
BEGIN
    EXEC(N'CREATE INDEX idx_order_outbox_status_next_attempt ON dbo.order_outbox(status, next_attempt_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_outbox') AND i.name = N'idx_order_outbox_status_next_attempt' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,next_attempt_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_outbox_status_next_attempt on dbo.order_outbox: expected (status, next_attempt_at).', 1;
END;
