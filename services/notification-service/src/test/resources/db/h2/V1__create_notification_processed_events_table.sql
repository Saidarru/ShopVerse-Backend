CREATE TABLE notification_processed_events (
    id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
    event_id NVARCHAR(64) NOT NULL CONSTRAINT uq_notif_events_event_id UNIQUE,
    event_type NVARCHAR(50) NOT NULL,
    status NVARCHAR(32) NOT NULL DEFAULT 'PROCESSING',
    created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at DATETIME2 NULL,
    last_error NVARCHAR(MAX) NULL
);

CREATE INDEX idx_notif_events_status ON notification_processed_events(status);

