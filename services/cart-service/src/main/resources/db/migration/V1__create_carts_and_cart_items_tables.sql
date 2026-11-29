IF OBJECT_ID(N'dbo.carts', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.carts (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        user_id BIGINT NOT NULL,
        status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_carts_user_status UNIQUE (user_id, status),
        CONSTRAINT ck_carts_status CHECK (status IN ('ACTIVE', 'CHECKED_OUT'))
    );
END;

IF NOT EXISTS (
    SELECT 1
    FROM sys.columns c
    JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.carts.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.carts', N'user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.carts') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.carts: missing NOT NULL column user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.carts ADD user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'user_id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.carts.user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.carts', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD status VARCHAR(30) NOT NULL DEFAULT ''ACTIVE'';');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'status'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 30 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.carts.status: expected VARCHAR(30) NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'status'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT df_carts_status DEFAULT ''ACTIVE'' FOR status;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'status'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'''active'''
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.carts.status: expected ''ACTIVE''.', 1;
END;

IF COL_LENGTH(N'dbo.carts', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'created_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.carts.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'created_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT df_carts_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'created_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.carts.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.carts', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'updated_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.carts.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'updated_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT df_carts_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.carts') AND c.name = N'updated_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.carts.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.carts') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT pk_carts PRIMARY KEY (id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.carts') AND kc.type = N'PK'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id'
)
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.carts: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.carts') AND name = N'uq_carts_user_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT uq_carts_user_status UNIQUE (user_id, status);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.carts') AND kc.name = N'uq_carts_user_status' AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id,status'
)
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_carts_user_status on dbo.carts: expected (user_id, status).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.carts') AND name = N'ck_carts_status')
BEGIN
    EXEC(N'ALTER TABLE dbo.carts ADD CONSTRAINT ck_carts_status CHECK (status IN (''ACTIVE'', ''CHECKED_OUT''));');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.carts') AND cc.name = N'ck_carts_status'
      AND LOWER(cc.definition) LIKE N'%status%'
      AND LOWER(cc.definition) LIKE N'%''active''%'
      AND LOWER(cc.definition) LIKE N'%''checked_out''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 4
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_carts_status on dbo.carts.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.carts') AND name = N'idx_carts_user_id')
BEGIN
    EXEC(N'CREATE INDEX idx_carts_user_id ON dbo.carts(user_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.carts') AND i.name = N'idx_carts_user_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'user_id'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_carts_user_id on dbo.carts: expected (user_id).', 1;
END;

IF OBJECT_ID(N'dbo.cart_items', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.cart_items (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        cart_id BIGINT NOT NULL,
        product_id BIGINT NOT NULL,
        quantity INT NOT NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES dbo.carts(id) ON DELETE CASCADE,
        CONSTRAINT uq_cart_items_cart_product UNIQUE (cart_id, product_id),
        CONSTRAINT ck_cart_items_quantity CHECK (quantity > 0)
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.cart_items', N'cart_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.cart_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.cart_items: missing NOT NULL column cart_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.cart_items ADD cart_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'cart_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.cart_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.cart_items', N'product_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.cart_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.cart_items: missing NOT NULL column product_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.cart_items ADD product_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'product_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.product_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.cart_items', N'quantity') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.cart_items') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.cart_items: missing NOT NULL column quantity on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.cart_items ADD quantity INT NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'quantity' AND LOWER(ty.name) = N'int' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.quantity: expected INT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.cart_items', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'created_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT df_cart_items_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'created_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.cart_items.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.cart_items', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.cart_items.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'updated_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT df_cart_items_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND c.name = N'updated_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.cart_items.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.cart_items') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT pk_cart_items PRIMARY KEY (id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND kc.type = N'PK'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id'
)
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.cart_items: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.cart_items') AND name = N'fk_cart_items_cart')
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES dbo.carts(id) ON DELETE CASCADE;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys fk
    JOIN sys.foreign_key_columns fkc ON fk.object_id = fkc.constraint_object_id
    JOIN sys.columns pc ON fkc.parent_object_id = pc.object_id AND fkc.parent_column_id = pc.column_id
    JOIN sys.columns rc ON fkc.referenced_object_id = rc.object_id AND fkc.referenced_column_id = rc.column_id
    WHERE fk.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND fk.name = N'fk_cart_items_cart'
      AND fk.referenced_object_id = OBJECT_ID(N'dbo.carts') AND pc.name = N'cart_id' AND rc.name = N'id' AND fk.delete_referential_action = 1
)
BEGIN
    THROW 50005, 'Incompatible foreign key fk_cart_items_cart on dbo.cart_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.cart_items') AND name = N'uq_cart_items_cart_product')
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT uq_cart_items_cart_product UNIQUE (cart_id, product_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND kc.name = N'uq_cart_items_cart_product' AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'cart_id,product_id'
)
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_cart_items_cart_product on dbo.cart_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.cart_items') AND name = N'ck_cart_items_quantity')
BEGIN
    EXEC(N'ALTER TABLE dbo.cart_items ADD CONSTRAINT ck_cart_items_quantity CHECK (quantity > 0);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.cart_items') AND cc.name = N'ck_cart_items_quantity'
      AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%quantity%>%0%'
      AND cc.definition NOT LIKE N'%=%'
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_cart_items_quantity on dbo.cart_items.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.cart_items') AND name = N'idx_cart_items_cart_id')
BEGIN
    EXEC(N'CREATE INDEX idx_cart_items_cart_id ON dbo.cart_items(cart_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.cart_items') AND i.name = N'idx_cart_items_cart_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'cart_id'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_cart_items_cart_id on dbo.cart_items: expected (cart_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.cart_items') AND name = N'idx_cart_items_product_id')
BEGIN
    EXEC(N'CREATE INDEX idx_cart_items_product_id ON dbo.cart_items(product_id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.cart_items') AND i.name = N'idx_cart_items_product_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'product_id'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_cart_items_product_id on dbo.cart_items: expected (product_id).', 1;
END;
