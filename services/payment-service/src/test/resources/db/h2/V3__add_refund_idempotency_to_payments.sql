ALTER TABLE payments ADD refund_idempotency_key VARCHAR(100) NULL;
CREATE INDEX idx_payments_refund_idempotency_key ON payments(refund_idempotency_key);

