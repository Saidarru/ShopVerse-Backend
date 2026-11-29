-- ============================================================================
-- Flyway Migration V5: Create AI Operational Reports Table (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Operational Intelligence)
-- ============================================================================

CREATE TABLE ai_operational_reports (
    id UUID PRIMARY KEY,
    report_date DATE NOT NULL,
    report_timezone VARCHAR(64) DEFAULT 'Asia/Kolkata' NOT NULL,
    generated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(32) NOT NULL,
    health_summary NVARCHAR(MAX) NOT NULL,
    services_analyzed NVARCHAR(MAX) NOT NULL,
    raw_evidence_json NVARCHAR(MAX) NOT NULL,
    recommendations_json NVARCHAR(MAX) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255) DEFAULT 'SYSTEM_SCHEDULER' NOT NULL,
    CONSTRAINT uq_ai_operational_reports_date_tz UNIQUE (report_date, report_timezone)
);

CREATE INDEX idx_ai_operational_reports_date ON ai_operational_reports (report_date DESC);
