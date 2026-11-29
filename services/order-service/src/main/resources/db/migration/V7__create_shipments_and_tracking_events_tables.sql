IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.orders for V7 shipments migration.', 1;
END;

IF OBJECT_ID(N'dbo.shipments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.shipments (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        shipment_number VARCHAR(64) NOT NULL,
        order_id BIGINT NOT NULL,
        order_number VARCHAR(36) NOT NULL,
        user_id BIGINT NOT NULL,
        carrier VARCHAR(50) NOT NULL,
        tracking_number VARCHAR(100) NOT NULL,
        status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
        recipient_name VARCHAR(255) NOT NULL,
        shipping_address NVARCHAR(500) NOT NULL,
        dispatched_at DATETIME NULL,
        estimated_delivery_at DATETIME NULL,
        delivered_at DATETIME NULL,
        cancel_reason NVARCHAR(255) NULL,
        version BIGINT NOT NULL DEFAULT 0,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_shipments_shipment_number UNIQUE (shipment_number),
        CONSTRAINT uq_shipments_order_id UNIQUE (order_id),
        CONSTRAINT uq_shipments_order_number UNIQUE (order_number),
        CONSTRAINT uq_shipments_tracking_number UNIQUE (tracking_number),
        CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE,
        CONSTRAINT ck_shipments_status CHECK (status IN (
            'PENDING', 'READY_FOR_PICKUP', 'PICKED_UP', 'IN_TRANSIT',
            'OUT_FOR_DELIVERY', 'DELIVERED', 'DELIVERY_FAILED',
            'RETURN_INITIATED', 'RETURNED', 'CANCELLED'
        ))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'shipment_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column shipment_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD shipment_number VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'shipment_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.shipment_number: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'order_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column order_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD order_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'order_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.order_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD order_number VARCHAR(36) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'order_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 36 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.order_number: expected VARCHAR(36) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'user_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'carrier') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column carrier on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD carrier VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'carrier' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.carrier: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'tracking_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column tracking_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD tracking_number VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'tracking_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.tracking_number: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD status VARCHAR(30) NOT NULL DEFAULT ''PENDING'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.status: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT df_shipments_status DEFAULT ''PENDING'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''pending''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipments.status: expected ''PENDING''.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'recipient_name') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column recipient_name on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD recipient_name VARCHAR(255) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'recipient_name' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.recipient_name: expected VARCHAR(255) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'shipping_address') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipments') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipments: missing NOT NULL column shipping_address on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipments ADD shipping_address NVARCHAR(500) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'shipping_address' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 1000 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.shipping_address: expected NVARCHAR(500) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'dispatched_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD dispatched_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'dispatched_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.dispatched_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'estimated_delivery_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD estimated_delivery_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'estimated_delivery_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.estimated_delivery_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'delivered_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD delivered_at DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'delivered_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.delivered_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'cancel_reason') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD cancel_reason NVARCHAR(255) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'cancel_reason' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 510 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.cancel_reason: expected NVARCHAR(255) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'version') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD version BIGINT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'version' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.version: expected BIGINT NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'version')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT df_shipments_version DEFAULT 0 FOR version;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'version' AND REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'') = N'0')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipments.version: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT df_shipments_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipments.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.shipments', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipments.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'updated_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT df_shipments_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND c.name = N'updated_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipments.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT pk_shipments PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.shipments: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'uq_shipments_shipment_number')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT uq_shipments_shipment_number UNIQUE (shipment_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND kc.name = N'uq_shipments_shipment_number' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'shipment_number')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_shipments_shipment_number on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'uq_shipments_order_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT uq_shipments_order_id UNIQUE (order_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND kc.name = N'uq_shipments_order_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_shipments_order_id on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'uq_shipments_order_number')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT uq_shipments_order_number UNIQUE (order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND kc.name = N'uq_shipments_order_number' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_shipments_order_number on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'uq_shipments_tracking_number')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT uq_shipments_tracking_number UNIQUE (tracking_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND kc.name = N'uq_shipments_tracking_number' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'tracking_number')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_shipments_tracking_number on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'fk_shipments_order')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys fk
    JOIN sys.foreign_key_columns fkc ON fk.object_id = fkc.constraint_object_id
    JOIN sys.columns pc ON fkc.parent_object_id = pc.object_id AND fkc.parent_column_id = pc.column_id
    JOIN sys.columns rc ON fkc.referenced_object_id = rc.object_id AND fkc.referenced_column_id = rc.column_id
    WHERE fk.parent_object_id = OBJECT_ID(N'dbo.shipments') AND fk.name = N'fk_shipments_order'
      AND fk.referenced_object_id = OBJECT_ID(N'dbo.orders') AND pc.name = N'order_id' AND rc.name = N'id' AND fk.delete_referential_action = 1
)
BEGIN
    THROW 50005, 'Incompatible foreign key fk_shipments_order on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'ck_shipments_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipments ADD CONSTRAINT ck_shipments_status CHECK (status IN (''PENDING'', ''READY_FOR_PICKUP'', ''PICKED_UP'', ''IN_TRANSIT'', ''OUT_FOR_DELIVERY'', ''DELIVERED'', ''DELIVERY_FAILED'', ''RETURN_INITIATED'', ''RETURNED'', ''CANCELLED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.shipments') AND cc.name = N'ck_shipments_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''pending''%'
      AND LOWER(cc.definition) LIKE N'%''ready_for_pickup''%'
      AND LOWER(cc.definition) LIKE N'%''picked_up''%'
      AND LOWER(cc.definition) LIKE N'%''in_transit''%'
      AND LOWER(cc.definition) LIKE N'%''out_for_delivery''%'
      AND LOWER(cc.definition) LIKE N'%''delivered''%'
      AND LOWER(cc.definition) LIKE N'%''delivery_failed''%'
      AND LOWER(cc.definition) LIKE N'%''return_initiated''%'
      AND LOWER(cc.definition) LIKE N'%''returned''%'
      AND LOWER(cc.definition) LIKE N'%''cancelled''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 20
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_shipments_status on dbo.shipments.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_user_id')
BEGIN
    EXEC(N'CREATE INDEX idx_shipments_user_id ON dbo.shipments(user_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipments') AND i.name = N'idx_shipments_user_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_shipments_user_id on dbo.shipments: expected (user_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_status')
BEGIN
    EXEC(N'CREATE INDEX idx_shipments_status ON dbo.shipments(status);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipments') AND i.name = N'idx_shipments_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status')
BEGIN
    THROW 50006, 'Incompatible existing index idx_shipments_status on dbo.shipments: expected (status).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_order_number')
BEGIN
    EXEC(N'CREATE INDEX idx_shipments_order_number ON dbo.shipments(order_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipments') AND i.name = N'idx_shipments_order_number' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number')
BEGIN
    THROW 50006, 'Incompatible existing index idx_shipments_order_number on dbo.shipments: expected (order_number).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_tracking_number')
BEGIN
    EXEC(N'CREATE INDEX idx_shipments_tracking_number ON dbo.shipments(tracking_number);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipments') AND i.name = N'idx_shipments_tracking_number' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'tracking_number')
BEGIN
    THROW 50006, 'Incompatible existing index idx_shipments_tracking_number on dbo.shipments: expected (tracking_number).', 1;
END;

IF OBJECT_ID(N'dbo.shipment_tracking_events', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.shipment_tracking_events (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        shipment_id BIGINT NOT NULL,
        external_event_id VARCHAR(128) NOT NULL,
        event_type VARCHAR(50) NOT NULL,
        status VARCHAR(30) NOT NULL,
        event_timestamp DATETIME NOT NULL,
        received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        carrier VARCHAR(50) NOT NULL,
        location NVARCHAR(255) NULL,
        description NVARCHAR(500) NULL,
        processing_status VARCHAR(30) NOT NULL DEFAULT 'PROCESSED',
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_tracking_events_external_id UNIQUE (external_event_id),
        CONSTRAINT fk_tracking_events_shipment FOREIGN KEY (shipment_id) REFERENCES dbo.shipments(id) ON DELETE CASCADE,
        CONSTRAINT ck_tracking_events_processing_status CHECK (processing_status IN (
            'PROCESSED', 'DUPLICATE', 'IGNORED_OUT_OF_ORDER', 'REJECTED_INVALID'
        ))
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'shipment_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column shipment_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD shipment_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'shipment_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.shipment_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'external_event_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column external_event_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD external_event_id VARCHAR(128) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'external_event_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 128 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.external_event_id: expected VARCHAR(128) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'event_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column event_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD event_type VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'event_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.event_type: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'status') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column status on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD status VARCHAR(30) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.status: expected VARCHAR(30) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'event_timestamp') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column event_timestamp on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD event_timestamp DATETIME NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'event_timestamp' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.event_timestamp: expected DATETIME NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'received_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'received_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.received_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'received_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT df_tracking_events_received_at DEFAULT CURRENT_TIMESTAMP FOR received_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'received_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipment_tracking_events.received_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'carrier') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.shipment_tracking_events: missing NOT NULL column carrier on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD carrier VARCHAR(50) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'carrier' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.carrier: expected VARCHAR(50) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'location') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD location NVARCHAR(255) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'location' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 510 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.location: expected NVARCHAR(255) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'description') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD description NVARCHAR(500) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'description' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 1000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.description: expected NVARCHAR(500) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'processing_status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD processing_status VARCHAR(30) NOT NULL DEFAULT ''PROCESSED'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'processing_status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.processing_status: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'processing_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT df_tracking_events_processing_status DEFAULT ''PROCESSED'' FOR processing_status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'processing_status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''processed''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipment_tracking_events.processing_status: expected ''PROCESSED''.', 1;
END;

IF COL_LENGTH(N'dbo.shipment_tracking_events', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.shipment_tracking_events.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT df_tracking_events_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.shipment_tracking_events.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT pk_shipment_tracking_events PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.shipment_tracking_events: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'uq_tracking_events_external_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT uq_tracking_events_external_id UNIQUE (external_event_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND kc.name = N'uq_tracking_events_external_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'external_event_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_tracking_events_external_id on dbo.shipment_tracking_events.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'fk_tracking_events_shipment')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT fk_tracking_events_shipment FOREIGN KEY (shipment_id) REFERENCES dbo.shipments(id) ON DELETE CASCADE;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys fk
    JOIN sys.foreign_key_columns fkc ON fk.object_id = fkc.constraint_object_id
    JOIN sys.columns pc ON fkc.parent_object_id = pc.object_id AND fkc.parent_column_id = pc.column_id
    JOIN sys.columns rc ON fkc.referenced_object_id = rc.object_id AND fkc.referenced_column_id = rc.column_id
    WHERE fk.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND fk.name = N'fk_tracking_events_shipment'
      AND fk.referenced_object_id = OBJECT_ID(N'dbo.shipments') AND pc.name = N'shipment_id' AND rc.name = N'id' AND fk.delete_referential_action = 1
)
BEGIN
    THROW 50005, 'Incompatible foreign key fk_tracking_events_shipment on dbo.shipment_tracking_events.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'ck_tracking_events_processing_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.shipment_tracking_events ADD CONSTRAINT ck_tracking_events_processing_status CHECK (processing_status IN (''PROCESSED'', ''DUPLICATE'', ''IGNORED_OUT_OF_ORDER'', ''REJECTED_INVALID''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND cc.name = N'ck_tracking_events_processing_status'
      AND LOWER(cc.definition) LIKE N'%processing_status%'
      AND LOWER(cc.definition) LIKE N'%''processed''%'
      AND LOWER(cc.definition) LIKE N'%''duplicate''%'
      AND LOWER(cc.definition) LIKE N'%''ignored_out_of_order''%'
      AND LOWER(cc.definition) LIKE N'%''rejected_invalid''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 8
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_tracking_events_processing_status on dbo.shipment_tracking_events.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'idx_tracking_events_shipment_id')
BEGIN
    EXEC(N'CREATE INDEX idx_tracking_events_shipment_id ON dbo.shipment_tracking_events(shipment_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND i.name = N'idx_tracking_events_shipment_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'shipment_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_tracking_events_shipment_id on dbo.shipment_tracking_events: expected (shipment_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'idx_tracking_events_external_id')
BEGIN
    EXEC(N'CREATE INDEX idx_tracking_events_external_id ON dbo.shipment_tracking_events(external_event_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND i.name = N'idx_tracking_events_external_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'external_event_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_tracking_events_external_id on dbo.shipment_tracking_events: expected (external_event_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND name = N'idx_tracking_events_event_timestamp')
BEGIN
    EXEC(N'CREATE INDEX idx_tracking_events_event_timestamp ON dbo.shipment_tracking_events(event_timestamp);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipment_tracking_events') AND i.name = N'idx_tracking_events_event_timestamp' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'event_timestamp')
BEGIN
    THROW 50006, 'Incompatible existing index idx_tracking_events_event_timestamp on dbo.shipment_tracking_events: expected (event_timestamp).', 1;
END;
