IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        email VARCHAR(255) NOT NULL UNIQUE,
        password_hash VARCHAR(255) NOT NULL,
        full_name VARCHAR(255) NOT NULL,
        role VARCHAR(50) NOT NULL DEFAULT 'CUSTOMER',
        created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
        updated_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'email') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.users') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.users: missing NOT NULL column email on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.users ADD email VARCHAR(255) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'email' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.email: expected VARCHAR(255) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'password_hash') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.users') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.users: missing NOT NULL column password_hash on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.users ADD password_hash VARCHAR(255) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'password_hash' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.password_hash: expected VARCHAR(255) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'full_name') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.users') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.users: missing NOT NULL column full_name on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.users ADD full_name VARCHAR(255) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'full_name' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.full_name: expected VARCHAR(255) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'role') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD role VARCHAR(50) NOT NULL DEFAULT ''CUSTOMER'';');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'role' AND LOWER(ty.name) = N'varchar' AND c.max_length = 50 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.role: expected VARCHAR(50) NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'role')
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT df_users_role DEFAULT ''CUSTOMER'' FOR role;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'role' AND REPLACE(REPLACE(LOWER(dc.definition), N'(', N''), N')', N'') = N'''customer''')
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.users.role: expected ''CUSTOMER''.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.created_at: expected DATETIME2 NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT df_users_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.users.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF COL_LENGTH(N'dbo.users', N'updated_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD updated_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.users') AND c.name = N'updated_at' AND LOWER(ty.name) = N'datetime2' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.users.updated_at: expected DATETIME2 NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'updated_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT df_users_updated_at DEFAULT CURRENT_TIMESTAMP FOR updated_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.users') AND c.name = N'updated_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.users.updated_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.users') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT pk_users PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.users') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.users: expected (id).', 1;
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID(N'dbo.users') AND kc.type = N'UQ'
      AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'email'
)
BEGIN
    IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.users') AND name = N'uq_users_email')
    BEGIN
        THROW 50004, 'Incompatible unique constraint uq_users_email on dbo.users.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.users ADD CONSTRAINT uq_users_email UNIQUE (email);');
END;
