ALTER TABLE orders ADD payment_deadline DATETIME NULL;
ALTER TABLE orders ADD gateway_order_id VARCHAR(64) NULL;

CREATE INDEX idx_orders_gateway_order_id ON orders(gateway_order_id);
CREATE INDEX idx_orders_payment_deadline ON orders(payment_deadline);

ALTER TABLE order_sagas ADD payment_deadline DATETIME NULL;
ALTER TABLE order_sagas ADD gateway_order_id VARCHAR(64) NULL;

