CREATE TABLE product_reservations (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    reservation_id VARCHAR(64) NOT NULL,
    order_number VARCHAR(64) NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
    unit_price DECIMAL(12,2) NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    sku VARCHAR(100) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at DATETIME NOT NULL,
    confirmed_at DATETIME NULL,
    released_at DATETIME NULL,
    release_reason VARCHAR(255) NULL,
    CONSTRAINT uq_product_reservations_res_id UNIQUE (reservation_id),
    CONSTRAINT fk_product_reservations_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT ck_product_reservations_quantity CHECK (quantity > 0),
    CONSTRAINT ck_product_reservations_unit_price CHECK (unit_price > 0),
    CONSTRAINT ck_product_reservations_status CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED'))
);

CREATE INDEX idx_product_reservations_order_number ON product_reservations(order_number);
CREATE INDEX idx_product_reservations_product_id ON product_reservations(product_id);
CREATE INDEX idx_product_reservations_status_expires ON product_reservations(status, expires_at);

