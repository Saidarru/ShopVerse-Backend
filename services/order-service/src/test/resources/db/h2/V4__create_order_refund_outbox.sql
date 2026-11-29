CREATE TABLE order_refund_outbox (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    order_number VARCHAR(36) NOT NULL,
    payment_id VARCHAR(64) NOT NULL,
    refund_idempotency_key VARCHAR(100) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    reason VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at DATETIME NULL,
    last_error VARCHAR(1000) NULL,
    CONSTRAINT uq_order_refund_outbox_key UNIQUE (refund_idempotency_key),
    CONSTRAINT ck_order_refund_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
);

CREATE INDEX idx_order_refund_outbox_poll ON order_refund_outbox(status, next_retry_at);
CREATE INDEX idx_order_refund_outbox_order ON order_refund_outbox(order_number);

