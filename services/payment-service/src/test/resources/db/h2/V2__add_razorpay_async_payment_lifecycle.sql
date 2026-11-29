ALTER TABLE payments ADD gateway_order_id VARCHAR(64) NULL;
ALTER TABLE payments ADD gateway_payment_id VARCHAR(64) NULL;
ALTER TABLE payments ADD payment_deadline DATETIME NULL;
ALTER TABLE payments ADD last_reconciled_at DATETIME NULL;
ALTER TABLE payments ADD refund_transaction_id VARCHAR(64) NULL;

ALTER TABLE payments DROP CONSTRAINT ck_payments_status;
ALTER TABLE payments ADD CONSTRAINT ck_payments_status CHECK (status IN ('CREATED', 'PENDING', 'SUCCESS', 'DECLINED', 'EXPIRED', 'UNKNOWN', 'REFUND_PENDING', 'REFUNDED', 'REFUND_FAILED'));

CREATE INDEX idx_payments_gateway_order_id ON payments(gateway_order_id);
CREATE INDEX idx_payments_payment_deadline ON payments(payment_deadline);

CREATE TABLE payment_webhook_events (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    event_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    order_number VARCHAR(36) NULL,
    payload NVARCHAR(MAX) NULL,
    processed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payment_webhook_events_event_id UNIQUE (event_id)
);

CREATE INDEX idx_payment_webhook_events_order_number ON payment_webhook_events(order_number);

CREATE TABLE payment_outbox (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    payload NVARCHAR(MAX) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_error NVARCHAR(1000) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at DATETIME NULL,
    CONSTRAINT ck_payment_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
);

CREATE INDEX idx_payment_outbox_status_next_retry ON payment_outbox(status, next_retry_at);

