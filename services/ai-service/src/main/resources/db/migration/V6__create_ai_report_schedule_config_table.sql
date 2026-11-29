-- ============================================================================
-- Flyway Migration V6: Create AI Report Schedule Config Table
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Operational Intelligence)
-- ============================================================================

IF OBJECT_ID(N'dbo.ai_report_schedule_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_report_schedule_config (
        id BIGINT NOT NULL,
        enabled BIT NOT NULL DEFAULT 1,
        frequency NVARCHAR(32) NOT NULL DEFAULT 'DAILY',
        schedule_time NVARCHAR(16) NOT NULL DEFAULT '08:00',
        timezone NVARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
        scope NVARCHAR(64) NOT NULL DEFAULT 'FULL_PLATFORM',
        last_run_at DATETIMEOFFSET(7) NULL,
        next_run_at DATETIMEOFFSET(7) NULL,
        updated_at DATETIMEOFFSET(7) NOT NULL DEFAULT SYSDATETIMEOFFSET(),
        updated_by NVARCHAR(255) NOT NULL DEFAULT 'SYSTEM',
        CONSTRAINT pk_ai_report_schedule_config PRIMARY KEY CLUSTERED (id)
    );

    INSERT INTO dbo.ai_report_schedule_config (id, enabled, frequency, schedule_time, timezone, scope, updated_at, updated_by)
    VALUES (1, 1, 'DAILY', '08:00', 'Asia/Kolkata', 'FULL_PLATFORM', SYSDATETIMEOFFSET(), 'SYSTEM');
END;
