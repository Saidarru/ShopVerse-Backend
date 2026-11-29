ALTER TABLE payment_webhook_events ADD status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED';
ALTER TABLE payment_webhook_events ADD retry_count INT NOT NULL DEFAULT 0;
ALTER TABLE payment_webhook_events ADD next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE payment_webhook_events ADD last_error NVARCHAR(1000) NULL;
ALTER TABLE payment_webhook_events ADD gateway_order_id VARCHAR(64) NULL;
ALTER TABLE payment_webhook_events ADD gateway_payment_id VARCHAR(64) NULL;

CREATE INDEX idx_payment_webhook_events_status_next_retry ON payment_webhook_events(status, next_retry_at);

