CREATE TABLE order_inventory_release_outbox (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    order_number VARCHAR(36) NOT NULL,
    reservation_id VARCHAR(64) NOT NULL,
    release_idempotency_key VARCHAR(100) NOT NULL,
    reason VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at DATETIME NULL,
    last_error VARCHAR(1000) NULL,
    CONSTRAINT uq_order_inventory_release_key UNIQUE (release_idempotency_key),
    CONSTRAINT ck_order_inventory_release_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_order_inventory_release_poll ON order_inventory_release_outbox(status, next_retry_at);
CREATE INDEX idx_order_inventory_release_order ON order_inventory_release_outbox(order_number);

