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
    CONSTRAINT uq_order_admin_audit_id UNIQUE (audit_id)
);

CREATE INDEX idx_order_admin_audit_created_at ON admin_audit_logs(created_at);
CREATE INDEX idx_order_admin_audit_actor ON admin_audit_logs(actor_user_id, created_at);
CREATE INDEX idx_order_admin_audit_resource ON admin_audit_logs(resource_type, resource_id);
CREATE INDEX idx_order_admin_audit_domain ON admin_audit_logs(domain, created_at);
CREATE INDEX idx_orders_admin_status_created ON orders(status, created_at);
CREATE INDEX idx_orders_admin_currency ON orders(currency, status);
CREATE INDEX idx_sagas_admin_state_updated ON order_sagas(state, updated_at);
CREATE INDEX idx_shipments_admin_status_carrier ON shipments(status, carrier);
