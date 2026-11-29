CREATE TABLE admin_audit_logs (
    id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
    audit_id VARCHAR(64) NOT NULL,
    actor_user_id BIGINT NOT NULL,
    actor_email VARCHAR(255) NOT NULL,
    action_type VARCHAR(80) NOT NULL,
    domain VARCHAR(40) NOT NULL,
    resource_type VARCHAR(60) NOT NULL,
    resource_id VARCHAR(100) NOT NULL,
    before_state NVARCHAR(2000) NULL,
    after_state NVARCHAR(2000) NULL,
    reason NVARCHAR(500) NULL,
    correlation_id VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payment_admin_audit_id UNIQUE (audit_id)
);

CREATE INDEX idx_payment_admin_audit_created_at ON admin_audit_logs(created_at);
CREATE INDEX idx_payment_admin_audit_actor ON admin_audit_logs(actor_user_id, created_at);
CREATE INDEX idx_payment_admin_audit_resource ON admin_audit_logs(resource_type, resource_id);
CREATE INDEX idx_payments_admin_status_created ON payments(status, created_at);
CREATE INDEX idx_payments_admin_currency_status ON payments(currency, status);
