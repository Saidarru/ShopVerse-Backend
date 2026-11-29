IF OBJECT_ID(N'dbo.order_sagas', N'U') IS NULL
BEGIN
    THROW 50000, 'Missing prerequisite table dbo.order_sagas for V2 order migration.', 1;
END;

IF EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND cc.name = N'ck_order_sagas_state'
      AND LOWER(cc.definition) LIKE N'%state%'
      AND LOWER(cc.definition) LIKE N'%''started''%'
      AND LOWER(cc.definition) LIKE N'%''reserving''%'
      AND LOWER(cc.definition) LIKE N'%''reserved''%'
      AND LOWER(cc.definition) LIKE N'%''order_persisted''%'
      AND LOWER(cc.definition) LIKE N'%''confirming''%'
      AND LOWER(cc.definition) LIKE N'%''completed''%'
      AND LOWER(cc.definition) LIKE N'%''compensating''%'
      AND LOWER(cc.definition) LIKE N'%''compensated''%'
      AND LOWER(cc.definition) LIKE N'%''compensation_failed''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND LOWER(cc.definition) LIKE N'%''manual_intervention''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 22
)
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas DROP CONSTRAINT ck_order_sagas_state;');
END;

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND name = N'ck_order_sagas_state')
BEGIN
    EXEC(N'ALTER TABLE dbo.order_sagas ADD CONSTRAINT ck_order_sagas_state CHECK (state IN (''STARTED'', ''RESERVING'', ''RESERVED'', ''ORDER_PERSISTED'', ''PAYMENT_PENDING'', ''CONFIRMING'', ''COMPLETED'', ''COMPENSATING'', ''COMPENSATED'', ''COMPENSATION_FAILED'', ''FAILED'', ''MANUAL_INTERVENTION''));');
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints cc
    WHERE cc.parent_object_id = OBJECT_ID(N'dbo.order_sagas') AND cc.name = N'ck_order_sagas_state'
      AND LOWER(cc.definition) LIKE N'%state%'
      AND LOWER(cc.definition) LIKE N'%''started''%'
      AND LOWER(cc.definition) LIKE N'%''reserving''%'
      AND LOWER(cc.definition) LIKE N'%''reserved''%'
      AND LOWER(cc.definition) LIKE N'%''order_persisted''%'
      AND LOWER(cc.definition) LIKE N'%''payment_pending''%'
      AND LOWER(cc.definition) LIKE N'%''confirming''%'
      AND LOWER(cc.definition) LIKE N'%''completed''%'
      AND LOWER(cc.definition) LIKE N'%''compensating''%'
      AND LOWER(cc.definition) LIKE N'%''compensated''%'
      AND LOWER(cc.definition) LIKE N'%''compensation_failed''%'
      AND LOWER(cc.definition) LIKE N'%''failed''%'
      AND LOWER(cc.definition) LIKE N'%''manual_intervention''%'
      AND (LEN(cc.definition) - LEN(REPLACE(cc.definition, N'''', N''))) = 24
)
BEGIN
    THROW 50004, 'Incompatible check constraint ck_order_sagas_state on dbo.order_sagas.', 1;
END;
