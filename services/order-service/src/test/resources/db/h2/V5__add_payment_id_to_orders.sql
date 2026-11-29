ALTER TABLE orders ADD payment_id VARCHAR(64) NULL;
CREATE INDEX idx_orders_payment_id ON orders(payment_id);

ALTER TABLE order_sagas ADD payment_id VARCHAR(64) NULL;
CREATE INDEX idx_order_sagas_payment_id ON order_sagas(payment_id);

