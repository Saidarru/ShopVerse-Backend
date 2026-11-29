CREATE TABLE payments (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    payment_id VARCHAR(64) NOT NULL,
    order_number VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    payment_method VARCHAR(50) NOT NULL DEFAULT 'MOCK_CARD',
    provider_transaction_id VARCHAR(64) NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    failure_reason VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payments_payment_id UNIQUE (payment_id),
    CONSTRAINT uq_payments_order UNIQUE (order_number),
    CONSTRAINT uq_payments_idempotency UNIQUE (idempotency_key),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCESS', 'DECLINED', 'UNKNOWN', 'REFUNDED'))
);

CREATE INDEX idx_payments_user_id ON payments(user_id);
CREATE INDEX idx_payments_order_number ON payments(order_number);
CREATE INDEX idx_payments_status ON payments(status);

