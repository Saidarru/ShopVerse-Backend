IF OBJECT_ID(N'dbo.products', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.products (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        name VARCHAR(150) NOT NULL,
        description VARCHAR(2000) NULL,
        sku VARCHAR(100) NOT NULL,
        price DECIMAL(12,2) NOT NULL,
        stock_quantity INT NOT NULL DEFAULT 0,
        category VARCHAR(100) NOT NULL,
        status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        modified_by VARCHAR(100) NOT NULL DEFAULT 'SYSTEM',
        CONSTRAINT uq_products_sku UNIQUE (sku),
        CONSTRAINT ck_products_price CHECK (price > 0),
        CONSTRAINT ck_products_stock CHECK (stock_quantity >= 0)
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'id'
      AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'name') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.products') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.products: missing NOT NULL column name on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.products ADD name VARCHAR(150) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'name'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 150 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.name: expected VARCHAR(150) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'description') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD description VARCHAR(2000) NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'description'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 2000 AND c.is_nullable = 1
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.description: expected VARCHAR(2000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'sku') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.products') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.products: missing NOT NULL column sku on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.products ADD sku VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'sku'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.sku: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'price') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.products') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.products: missing NOT NULL column price on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.products ADD price DECIMAL(12,2) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'price'
      AND LOWER(ty.name) = N'decimal' AND c.precision = 12 AND c.scale = 2 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.price: expected DECIMAL(12,2) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'stock_quantity') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD stock_quantity INT NOT NULL DEFAULT 0;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'stock_quantity'
      AND LOWER(ty.name) = N'int' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.stock_quantity: expected INT NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'stock_quantity'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT df_products_stock_quantity DEFAULT 0 FOR stock_quantity;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'stock_quantity'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'0'
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.products.stock_quantity: expected 0.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'category') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.products') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.products: missing NOT NULL column category on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.products ADD category VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'category'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.category: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD status VARCHAR(20) NOT NULL DEFAULT ''ACTIVE'';');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'status'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'status'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT df_products_status DEFAULT ''ACTIVE'' FOR status;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'status'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'''active'''
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.products.status: expected ''ACTIVE''.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'created_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'created_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT df_products_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'created_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.products.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'updated_at'
      AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.updated_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'updated_at'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT df_products_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'updated_at'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp')
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.products.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.products', N'modified_by') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD modified_by VARCHAR(100) NOT NULL DEFAULT ''SYSTEM'';');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id
    WHERE c.object_id = OBJECT_ID(N'dbo.products') AND c.name = N'modified_by'
      AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0
)
BEGIN
    THROW 50001, 'Incompatible column dbo.products.modified_by: expected VARCHAR(100) NOT NULL.', 1;
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'modified_by'
)
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT df_products_modified_by DEFAULT ''SYSTEM'' FOR modified_by;');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
    WHERE dc.parent_object_id = OBJECT_ID(N'dbo.products') AND c.name = N'modified_by'
      AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) = N'''system'''
)
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.products.modified_by: expected ''SYSTEM''.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.products') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT pk_products PRIMARY KEY (id);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.products') AND kc.type = N'PK'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id'
)
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.products: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.products') AND name = N'uq_products_sku')
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT uq_products_sku UNIQUE (sku);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.products') AND kc.name = N'uq_products_sku' AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'sku'
)
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_products_sku on dbo.products: expected (sku).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.products') AND name = N'ck_products_price')
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT ck_products_price CHECK (price > 0);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.products') AND cc.name = N'ck_products_price'
      AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%price%>%0%'
      AND cc.definition NOT LIKE N'%=%'
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_products_price on dbo.products.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.products') AND name = N'ck_products_stock')
BEGIN
    EXEC(N'ALTER TABLE dbo.products ADD CONSTRAINT ck_products_stock CHECK (stock_quantity >= 0);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.products') AND cc.name = N'ck_products_stock'
      AND REPLACE(REPLACE(LOWER(cc.definition), N'[', N''), N']', N'') LIKE N'%stock_quantity%>=%0%'
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_products_stock on dbo.products.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'idx_products_category')
BEGIN
    EXEC(N'CREATE INDEX idx_products_category ON dbo.products(category);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.products') AND i.name = N'idx_products_category' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'category'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_products_category on dbo.products: expected (category).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'idx_products_status')
BEGIN
    EXEC(N'CREATE INDEX idx_products_status ON dbo.products(status);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.products') AND i.name = N'idx_products_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_products_status on dbo.products: expected (status).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'idx_products_category_status')
BEGIN
    EXEC(N'CREATE INDEX idx_products_category_status ON dbo.products(category, status);');
END;
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes i
    WHERE i.object_id = OBJECT_ID(N'dbo.products') AND i.name = N'idx_products_category_status' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N''
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'category,status'
)
BEGIN
    THROW 50006, 'Incompatible existing index idx_products_category_status on dbo.products: expected (category, status).', 1;
END;
