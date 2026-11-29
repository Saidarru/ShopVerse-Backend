IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.users for V2 user migration.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'phone_number') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD phone_number VARCHAR(20) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'phone_number' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.phone_number: expected VARCHAR(20) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'status') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD status VARCHAR(20) NOT NULL DEFAULT ''ACTIVE'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'status' AND LOWER(ty.name) = N'varchar' AND c.max_length = 20 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.status: expected VARCHAR(20) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'status')
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT df_users_status DEFAULT ''ACTIVE'' FOR status;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'status' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''active''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.users.status: expected ''ACTIVE''.', 1;
END;
