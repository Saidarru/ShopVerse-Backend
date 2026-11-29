IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.orders for V8 order address snapshots migration.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'shipping_address_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD shipping_address_id BIGINT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'shipping_address_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.shipping_address_id: expected BIGINT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'billing_address_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD billing_address_id BIGINT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'billing_address_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.billing_address_id: expected BIGINT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'shipping_address_snapshot') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD shipping_address_snapshot NVARCHAR(MAX) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'shipping_address_snapshot' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.shipping_address_snapshot: expected NVARCHAR(MAX) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.orders', N'billing_address_snapshot') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.orders ADD billing_address_snapshot NVARCHAR(MAX) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.orders') AND c.name = N'billing_address_snapshot' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = -1 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.orders.billing_address_snapshot: expected NVARCHAR(MAX) NULL.', 1;
END;
