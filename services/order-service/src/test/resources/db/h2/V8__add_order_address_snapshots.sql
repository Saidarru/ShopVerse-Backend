ALTER TABLE orders ADD shipping_address_id BIGINT NULL;
ALTER TABLE orders ADD billing_address_id BIGINT NULL;
ALTER TABLE orders ADD shipping_address_snapshot NVARCHAR(MAX) NULL;
ALTER TABLE orders ADD billing_address_snapshot NVARCHAR(MAX) NULL;
