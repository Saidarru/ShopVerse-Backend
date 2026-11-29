IF OBJECT_ID(N'dbo.orders', N'U') IS NULL OR OBJECT_ID(N'dbo.order_sagas', N'U') IS NULL OR OBJECT_ID(N'dbo.shipments', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite tables dbo.orders, dbo.order_sagas or dbo.shipments for V9 order migration.', 1;
END;

IF OBJECT_ID(N'dbo.admin_audit_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.admin_audit_logs (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        audit_id VARCHAR(64) NOT NULL,
        actor_user_id BIGINT NOT NULL,
        actor_email VARCHAR(255) NOT NULL,
        action_type VARCHAR(80) NOT NULL,
        domain VARCHAR(40) NOT NULL,
        resource_type VARCHAR(60) NOT NULL,
        resource_id VARCHAR(100) NOT NULL,
        before_state NVARCHAR(2000) NULL,
        after_state NVARCHAR(2000) NULL,
        reason NVARCHAR(500) NULL,
        correlation_id VARCHAR(64) NULL,
        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
        CONSTRAINT uq_order_admin_audit_id UNIQUE (audit_id)
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0 AND c.is_identity = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.id: expected BIGINT IDENTITY(1,1) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'audit_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column audit_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD audit_id VARCHAR(64) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'audit_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.audit_id: expected VARCHAR(64) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'actor_user_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column actor_user_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD actor_user_id BIGINT NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'actor_user_id' AND LOWER(ty.name) = N'bigint' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.actor_user_id: expected BIGINT NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'actor_email') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column actor_email on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD actor_email VARCHAR(255) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'actor_email' AND LOWER(ty.name) = N'varchar' AND c.max_length = 255 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.actor_email: expected VARCHAR(255) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'action_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column action_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD action_type VARCHAR(80) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'action_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 80 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.action_type: expected VARCHAR(80) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'domain') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column domain on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD domain VARCHAR(40) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'domain' AND LOWER(ty.name) = N'varchar' AND c.max_length = 40 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.domain: expected VARCHAR(40) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'resource_type') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column resource_type on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD resource_type VARCHAR(60) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'resource_type' AND LOWER(ty.name) = N'varchar' AND c.max_length = 60 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.resource_type: expected VARCHAR(60) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'resource_id') IS NULL
BEGIN
    IF EXISTS (SELECT 1 FROM sys.partitions WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND index_id IN (0, 1) AND rows > 0)
    BEGIN
        THROW 50002, 'Incompatible table dbo.admin_audit_logs: missing NOT NULL column resource_id on non-empty table.', 1;
    END;
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD resource_id VARCHAR(100) NOT NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'resource_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 100 AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.resource_id: expected VARCHAR(100) NOT NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'before_state') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD before_state NVARCHAR(2000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'before_state' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 4000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.before_state: expected NVARCHAR(2000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'after_state') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD after_state NVARCHAR(2000) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'after_state' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 4000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.after_state: expected NVARCHAR(2000) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'reason') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD reason NVARCHAR(500) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'reason' AND LOWER(ty.name) = N'nvarchar' AND c.max_length = 1000 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.reason: expected NVARCHAR(500) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'correlation_id') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD correlation_id VARCHAR(64) NULL;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'correlation_id' AND LOWER(ty.name) = N'varchar' AND c.max_length = 64 AND c.is_nullable = 1)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.correlation_id: expected VARCHAR(64) NULL.', 1;
END;

IF COL_LENGTH(N'dbo.admin_audit_logs', N'created_at') IS NULL
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types ty ON c.user_type_id = ty.user_type_id WHERE c.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'created_at' AND LOWER(ty.name) = N'datetime' AND c.is_nullable = 0)
BEGIN
    THROW 50001, 'Incompatible column dbo.admin_audit_logs.created_at: expected DATETIME NOT NULL.', 1;
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'created_at')
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD CONSTRAINT df_order_admin_audit_created_at DEFAULT CURRENT_TIMESTAMP FOR created_at;');
END;
IF NOT EXISTS (SELECT 1 FROM sys.default_constraints dc JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id WHERE dc.parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND c.name = N'created_at' AND LOWER(REPLACE(REPLACE(dc.definition, N'(', N''), N')', N'')) IN (N'getdate', N'current_timestamp'))
BEGIN
    THROW 50003, 'Incompatible default constraint on dbo.admin_audit_logs.created_at: expected CURRENT_TIMESTAMP.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND type = N'PK')
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD CONSTRAINT pk_order_admin_audit_logs PRIMARY KEY (id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND kc.type = N'PK' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'id')
BEGIN
    THROW 50004, 'Incompatible primary key on dbo.admin_audit_logs: expected (id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND name = N'uq_order_admin_audit_id')
BEGIN
    EXEC(N'ALTER TABLE dbo.admin_audit_logs ADD CONSTRAINT uq_order_admin_audit_id UNIQUE (audit_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.key_constraints kc WHERE kc.parent_object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND kc.name = N'uq_order_admin_audit_id' AND kc.type = N'UQ' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = kc.parent_object_id AND ic.index_id = kc.unique_index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'audit_id')
BEGIN
    THROW 50004, 'Incompatible unique constraint uq_order_admin_audit_id on dbo.admin_audit_logs.', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND name = N'idx_order_admin_audit_created_at')
BEGIN
    EXEC(N'CREATE INDEX idx_order_admin_audit_created_at ON dbo.admin_audit_logs(created_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND i.name = N'idx_order_admin_audit_created_at' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'created_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_admin_audit_created_at on dbo.admin_audit_logs: expected (created_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND name = N'idx_order_admin_audit_actor')
BEGIN
    EXEC(N'CREATE INDEX idx_order_admin_audit_actor ON dbo.admin_audit_logs(actor_user_id, created_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND i.name = N'idx_order_admin_audit_actor' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'actor_user_id,created_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_admin_audit_actor on dbo.admin_audit_logs: expected (actor_user_id, created_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND name = N'idx_order_admin_audit_resource')
BEGIN
    EXEC(N'CREATE INDEX idx_order_admin_audit_resource ON dbo.admin_audit_logs(resource_type, resource_id);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND i.name = N'idx_order_admin_audit_resource' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'resource_type,resource_id')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_admin_audit_resource on dbo.admin_audit_logs: expected (resource_type, resource_id).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND name = N'idx_order_admin_audit_domain')
BEGIN
    EXEC(N'CREATE INDEX idx_order_admin_audit_domain ON dbo.admin_audit_logs(domain, created_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.admin_audit_logs') AND i.name = N'idx_order_admin_audit_domain' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'domain,created_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_order_admin_audit_domain on dbo.admin_audit_logs: expected (domain, created_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_admin_status_created')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_admin_status_created ON dbo.orders(status, created_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_admin_status_created' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,created_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_admin_status_created on dbo.orders: expected (status, created_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.orders') AND name = N'idx_orders_admin_currency')
BEGIN
    EXEC(N'CREATE INDEX idx_orders_admin_currency ON dbo.orders(currency, status);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.orders') AND i.name = N'idx_orders_admin_currency' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'currency,status')
BEGIN
    THROW 50006, 'Incompatible existing index idx_orders_admin_currency on dbo.orders: expected (currency, status).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'idx_sagas_admin_state_updated')
BEGIN
    EXEC(N'CREATE INDEX idx_sagas_admin_state_updated ON dbo.order_sagas(state, updated_at);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.order_sagas') AND i.name = N'idx_sagas_admin_state_updated' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'state,updated_at')
BEGIN
    THROW 50006, 'Incompatible existing index idx_sagas_admin_state_updated on dbo.order_sagas: expected (state, updated_at).', 1;
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_admin_status_carrier')
BEGIN
    EXEC(N'CREATE INDEX idx_shipments_admin_status_carrier ON dbo.shipments(status, carrier);');
END;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id = OBJECT_ID(N'dbo.shipments') AND i.name = N'idx_shipments_admin_status_carrier' AND i.is_unique = 0 AND ISNULL(i.filter_definition, N'') = N'' AND (SELECT STUFF((SELECT N',' + c.name FROM sys.index_columns ic JOIN sys.columns c ON ic.object_id = c.object_id AND ic.column_id = c.column_id WHERE ic.object_id = i.object_id AND ic.index_id = i.index_id AND ic.is_included_column = 0 ORDER BY ic.key_ordinal FOR XML PATH(N''), TYPE).value(N'.', N'NVARCHAR(MAX)'), 1, 1, N'')) = N'status,carrier')
BEGIN
    THROW 50006, 'Incompatible existing index idx_shipments_admin_status_carrier on dbo.shipments: expected (status, carrier).', 1;
END;
