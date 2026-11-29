CREATE TABLE shipments (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    shipment_number VARCHAR(64) NOT NULL,
    order_id BIGINT NOT NULL,
    order_number VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    carrier VARCHAR(50) NOT NULL,
    tracking_number VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    recipient_name VARCHAR(255) NOT NULL,
    shipping_address NVARCHAR(500) NOT NULL,
    dispatched_at DATETIME NULL,
    estimated_delivery_at DATETIME NULL,
    delivered_at DATETIME NULL,
    cancel_reason NVARCHAR(255) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_shipments_shipment_number UNIQUE (shipment_number),
    CONSTRAINT uq_shipments_order_id UNIQUE (order_id),
    CONSTRAINT uq_shipments_order_number UNIQUE (order_number),
    CONSTRAINT uq_shipments_tracking_number UNIQUE (tracking_number),
    CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT ck_shipments_status CHECK (status IN (
        'PENDING', 'READY_FOR_PICKUP', 'PICKED_UP', 'IN_TRANSIT',
        'OUT_FOR_DELIVERY', 'DELIVERED', 'DELIVERY_FAILED',
        'RETURN_INITIATED', 'RETURNED', 'CANCELLED'
    ))
);

CREATE INDEX idx_shipments_user_id ON shipments(user_id);
CREATE INDEX idx_shipments_status ON shipments(status);
CREATE INDEX idx_shipments_order_number ON shipments(order_number);
CREATE INDEX idx_shipments_tracking_number ON shipments(tracking_number);

CREATE TABLE shipment_tracking_events (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    shipment_id BIGINT NOT NULL,
    external_event_id VARCHAR(128) NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL,
    event_timestamp DATETIME NOT NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    carrier VARCHAR(50) NOT NULL,
    location NVARCHAR(255) NULL,
    description NVARCHAR(500) NULL,
    processing_status VARCHAR(30) NOT NULL DEFAULT 'PROCESSED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_tracking_events_external_id UNIQUE (external_event_id),
    CONSTRAINT fk_tracking_events_shipment FOREIGN KEY (shipment_id) REFERENCES shipments(id) ON DELETE CASCADE,
    CONSTRAINT ck_tracking_events_processing_status CHECK (processing_status IN (
        'PROCESSED', 'DUPLICATE', 'IGNORED_OUT_OF_ORDER', 'REJECTED_INVALID'
    ))
);

CREATE INDEX idx_tracking_events_shipment_id ON shipment_tracking_events(shipment_id);
CREATE INDEX idx_tracking_events_external_id ON shipment_tracking_events(external_event_id);
CREATE INDEX idx_tracking_events_event_timestamp ON shipment_tracking_events(event_timestamp);
