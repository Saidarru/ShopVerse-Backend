IF OBJECT_ID(N'dbo.products', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.products for V2 product_reservations migration.', 1;
END;

IF OBJECT_ID(N'dbo.product_reservations', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.product_reservations (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        reservation_id VARCHAR(64) NOT NULL,
        order_number VARCHAR(64) NOT NULL,
        product_id BIGINT NOT NULL,
        quantity INT NOT NULL,
        status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
        unit_price DECIMAL(12,2) NOT NULL,
        product_name VARCHAR(150) NOT NULL,
        sku VARCHAR(100) NOT NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        expires_at DATETIME NOT NULL,
        confirmed_at DATETIME NULL,
        released_at DATETIME NULL,
        release_reason VARCHAR(255) NULL,
        CONSTRAINT uq_product_reservations_res_id UNIQUE (reservation_id),
        CONSTRAINT fk_product_reservations_product FOREIGN KEY (product_id) REFERENCES dbo.products(id),
        CONSTRAINT ck_product_reservations_quantity CHECK (quantity > 0),
        CONSTRAINT ck_product_reservations_unit_price CHECK (unit_price > 0),
        CONSTRAINT ck_product_reservations_status CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED'))
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'reservation_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column reservation_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD reservation_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'reservation_id'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.reservation_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'order_number') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column order_number on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD order_number VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'order_number'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.order_number: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'product_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column product_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD product_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'product_id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.product_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'quantity') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column quantity on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD quantity INT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'quantity'
      AND LOWER(ty.name) = N'int' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.quantity: expected INT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD status VARCHAR(20) NOT NULL DEFAULT ''RESERVED'';');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'status'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'status'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT df_product_reservations_status DEFAULT ''RESERVED'' FOR status;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'status'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'''reserved'''
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.product_reservations.status: expected ''RESERVED''.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'unit_price') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column unit_price on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD unit_price DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'unit_price'
      AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.unit_price: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'product_name') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column product_name on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD product_name VARCHAR(150) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'product_name'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 150 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.product_name: expected VARCHAR(150) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'sku') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column sku on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD sku VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'sku'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.sku: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'created_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'created_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT df_product_reservations_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'created_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.product_reservations.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'updated_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'updated_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT df_product_reservations_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'updated_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.product_reservations.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'expires_at') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.product_reservations: missing NOT NULL column expires_at on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.product_reservations ADD expires_at DATETIME NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'expires_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.expires_at: expected DATETIME NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'confirmed_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD confirmed_at DATETIME NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'confirmed_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.confirmed_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'released_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD released_at DATETIME NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'released_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.released_at: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.product_reservations', N'release_reason') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD release_reason VARCHAR(255) NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.product_reservations') AND c.name = N'release_reason'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.product_reservations.release_reason: expected VARCHAR(255) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT pk_product_reservations PRIMARY KEY (id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND kc.type = N'PK'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id'
)
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.product_reservations: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'uq_product_reservations_res_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT uq_product_reservations_res_id UNIQUE (reservation_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND kc.name = N'uq_product_reservations_res_id' AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'reservation_id'
)
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_product_reservations_res_id on dbo.product_reservations.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'fk_product_reservations_product')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT fk_product_reservations_product FOREIGN KEY (product_id) REFERENCES dbo.products(id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys fk
    JOIN sys.foreign_key_columns fkc ON fk.object_id = fkc.constraint_object_id
    JOIN sys.columns pc ON fkc.parent_object_id = pc.object_id AND fkc.parent_column_id = pc.column_id
    JOIN sys.columns rc ON fkc.referenced_object_id = rc.object_id AND fkc.referenced_column_id = rc.column_id
    WHERE fk.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND fk.name = N'fk_product_reservations_product'
      AND fk.referenced_object_id = OBJECT_ID(N'dbo.products') AND pc.name = N'product_id' AND rc.name = N'id' AND fk.delete_referential_action = 0
)
BEGIN
    THROW 50005, 'Incompatible foreign key fk_product_reservations_product on dbo.product_reservations.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'ck_product_reservations_quantity')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT ck_product_reservations_quantity CHECK (quantity > 0);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND cc.name = N'ck_product_reservations_quantity'
      AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%quantity%>%0%'
      AND cc.definition NOT LIKE N'%=%'
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_product_reservations_quantity on dbo.product_reservations.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'ck_product_reservations_unit_price')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT ck_product_reservations_unit_price CHECK (unit_price > 0);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND cc.name = N'ck_product_reservations_unit_price'
      AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%unit_price%>%0%'
      AND cc.definition NOT LIKE N'%=%'
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_product_reservations_unit_price on dbo.product_reservations.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'ck_product_reservations_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.product_reservations ADD CONSTRAINT ck_product_reservations_status CHECK (status IN (''RESERVED'', ''CONFIRMED'', ''RELEASED''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND cc.name = N'ck_product_reservations_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''reserved''%'
      AND LOWER(cc.definition) LIKE N'%''confirmed''%'
      AND LOWER(cc.definition) LIKE N'%''released''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 6
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_product_reservations_status on dbo.product_reservations.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'idx_product_reservations_order_number')
BEGIN
    EXEC(N'CREATE INDEX idx_product_reservations_order_number ON dbo.product_reservations(order_number);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.product_reservations') AND i.name = N'idx_product_reservations_order_number' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'order_number'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_product_reservations_order_number on dbo.product_reservations: expected (order_number).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'idx_product_reservations_product_id')
BEGIN
    EXEC(N'CREATE INDEX idx_product_reservations_product_id ON dbo.product_reservations(product_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.product_reservations') AND i.name = N'idx_product_reservations_product_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'product_id'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_product_reservations_product_id on dbo.product_reservations: expected (product_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'idx_product_reservations_status_expires')
BEGIN
    EXEC(N'CREATE INDEX idx_product_reservations_status_expires ON dbo.product_reservations(status, expires_at);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.product_reservations') AND i.name = N'idx_product_reservations_status_expires' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,expires_at'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_product_reservations_status_expires on dbo.product_reservations: expected (status, expires_at).', 1;
END;
