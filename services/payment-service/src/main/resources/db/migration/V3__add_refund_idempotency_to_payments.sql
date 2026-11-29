IF OBJECT_ID(N'dbo.payments', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.payments for V3 payment migration.', 1;
END;

IF COL_LENGTH(N'dbo.payments', N'refund_idempotency_key') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.payments ADD refund_idempotency_key VARCHAR(100) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.payments') AND c.name = N'refund_idempotency_key' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.payments.refund_idempotency_key: expected VARCHAR(100) NULL.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.payments') AND name = N'idx_payments_refund_idempotency_key')
BEGIN
    EXEC(N'CREATE INDEX idx_payments_refund_idempotency_key ON dbo.payments(refund_idempotency_key);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.payments') AND i.name = N'idx_payments_refund_idempotency_key' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'refund_idempotency_key')
BEGIN
    THROW 50006, 'Incompatible existing index idx_payments_refund_idempotency_key on dbo.payments: expected (refund_idempotency_key).', 1;
END;
