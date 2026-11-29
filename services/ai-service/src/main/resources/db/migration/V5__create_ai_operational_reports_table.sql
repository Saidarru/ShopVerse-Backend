-- ============================================================================
-- Flyway Migration V5: Create AI Operational Reports Table
-- Target: Microsoft SQL Server 2019+
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Operational Intelligence)
-- ============================================================================

IF OBJECT_ID(N'dbo.ai_operational_reports', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ai_operational_reports (
        id UNIQUEIDENTIFIER NOT NULL DEFAULT NEWSEQUENTIALID(),
        report_date DATE NOT NULL,
        report_timezone NVARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
        generated_at DATETIMEOFFSET(7) NOT NULL DEFAULT SYSDATETIMEOFFSET(),
        status NVARCHAR(32) NOT NULL,
        health_summary NVARCHAR(MAX) NOT NULL,
        services_analyzed NVARCHAR(MAX) NOT NULL,
        raw_evidence_json NVARCHAR(MAX) NOT NULL,
        recommendations_json NVARCHAR(MAX) NOT NULL,
        created_at DATETIMEOFFSET(7) NOT NULL DEFAULT SYSDATETIMEOFFSET(),
        created_by NVARCHAR(255) NOT NULL DEFAULT 'SYSTEM_SCHEDULER',
        CONSTRAINT pk_ai_operational_reports PRIMARY KEY CLUSTERED (id),
        CONSTRAINT uq_ai_operational_reports_date_tz UNIQUE (report_date, report_timezone)
    );
END;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes 
    WHERE object_id = OBJECT_ID(N'dbo.ai_operational_reports') 
      AND name = N'idx_ai_operational_reports_date'
)
BEGIN
    CREATE NONCLUSTERED INDEX idx_ai_operational_reports_date 
    ON dbo.ai_operational_reports (report_date DESC);
END;
