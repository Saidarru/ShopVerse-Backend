-- ============================================================================
-- Flyway Migration V6: Create AI Report Schedule Config Table (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: AI-SERVICE (ShopVerse AI Phase 5 Operational Intelligence)
-- ============================================================================

CREATE TABLE ai_report_schedule_config (
    id BIGINT PRIMARY KEY,
    enabled BOOLEAN DEFAULT TRUE NOT NULL,
    frequency VARCHAR(32) DEFAULT 'DAILY' NOT NULL,
    schedule_time VARCHAR(16) DEFAULT '08:00' NOT NULL,
    timezone VARCHAR(64) DEFAULT 'Asia/Kolkata' NOT NULL,
    scope VARCHAR(64) DEFAULT 'FULL_PLATFORM' NOT NULL,
    last_run_at TIMESTAMP WITH TIME ZONE NULL,
    next_run_at TIMESTAMP WITH TIME ZONE NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_by VARCHAR(255) DEFAULT 'SYSTEM' NOT NULL
);

INSERT INTO ai_report_schedule_config (id, enabled, frequency, schedule_time, timezone, scope, updated_at, updated_by)
VALUES (1, TRUE, 'DAILY', '08:00', 'Asia/Kolkata', 'FULL_PLATFORM', CURRENT_TIMESTAMP, 'SYSTEM');
