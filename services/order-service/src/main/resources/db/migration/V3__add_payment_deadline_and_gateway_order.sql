IF OBJECT_ID(N'dbo.orders', N'U') IS NULL OR OBJECT_ID(N'dbo.order_sagas', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite tables dbo.orders or dbo.order_sagas for V3 order migration.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'payment_deadline') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD payment_deadline DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'payment_deadline' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.payment_deadline: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'gateway_order_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD gateway_order_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'gateway_order_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.gateway_order_id: expected VARCHAR(64) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_gateway_order_id')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_gateway_order_id ON dbo.orders(gateway_order_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_gateway_order_id' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'gateway_order_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_gateway_order_id on dbo.orders: expected (gateway_order_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_payment_deadline')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_payment_deadline ON dbo.orders(payment_deadline);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_payment_deadline' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'payment_deadline')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_payment_deadline on dbo.orders: expected (payment_deadline).', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'payment_deadline') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD payment_deadline DATETIME NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'payment_deadline' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.payment_deadline: expected DATETIME NULL.', 1;
END;

IF COL_LENGTH(N'dbo.order_sagas', N'gateway_order_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD gateway_order_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.order_sagas') AND c.name = N'gateway_order_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.order_sagas.gateway_order_id: expected VARCHAR(64) NULL.', 1;
END;
