CREATE TABLE user_outbox (
    id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
    event_id NVARCHAR(64) NOT NULL CONSTRAINT uq_user_outbox_event_id UNIQUE,
    event_type NVARCHAR(50) NOT NULL,
    aggregate_id NVARCHAR(50) NOT NULL,
    payload NVARCHAR(MAX) NOT NULL,
    correlation_id NVARCHAR(64) NULL,
    trace_id NVARCHAR(64) NULL,
    status NVARCHAR(32) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at DATETIME2 NULL,
    last_error NVARCHAR(MAX) NULL
);

CREATE INDEX idx_user_outbox_status_attempt ON user_outbox(status, next_attempt_at);
CREATE INDEX idx_user_outbox_aggregate ON user_outbox(aggregate_id);
