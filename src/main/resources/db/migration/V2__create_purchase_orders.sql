CREATE TABLE purchase_orders (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    po_number VARCHAR(40) NOT NULL,
    vendor_id BIGINT NOT NULL,
    vendor_name_snapshot VARCHAR(200) NOT NULL,
    target_warehouse_code VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL,
    created_by VARCHAR(32) NOT NULL,
    created_at TIMESTAMP,
    confirmed_by VARCHAR(32),
    confirmed_at TIMESTAMP,
    confirmed_date DATE,
    expected_arrival_date DATE,
    received_by VARCHAR(32),
    received_at TIMESTAMP,
    received_date DATE,
    inventory_change_type VARCHAR(20),
    inventory_request JSONB,
    note VARCHAR(500),

    CONSTRAINT uq_purchase_orders_po_number UNIQUE (po_number),
    CONSTRAINT fk_purchase_orders_vendor FOREIGN KEY (vendor_id) REFERENCES vendors (id),
    CONSTRAINT ck_purchase_orders_status
        CHECK (status IN ('DRAFT', 'CONFIRMED', 'RECEIVED', 'CANCELED')),
    CONSTRAINT ck_purchase_orders_inventory_request CHECK (
        (inventory_change_type IS NULL AND inventory_request IS NULL)
        OR (
            inventory_change_type IS NOT NULL
            AND inventory_change_type = 'PO_RECEIVE'
            AND inventory_request IS NOT NULL
            AND jsonb_typeof(inventory_request) = 'object'
        )
    )
);

CREATE TABLE purchase_order_lines (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    po_id BIGINT NOT NULL,
    line_no INTEGER NOT NULL,
    sku VARCHAR(64) NOT NULL,
    name_snapshot VARCHAR(200) NOT NULL,
    unit_snapshot VARCHAR(8) NOT NULL,
    unit_price_snapshot DECIMAL(19, 2) NOT NULL,
    ordered_quantity INTEGER NOT NULL,
    received_quantity INTEGER NOT NULL DEFAULT 0,

    CONSTRAINT fk_purchase_order_lines_order FOREIGN KEY (po_id) REFERENCES purchase_orders (id),
    CONSTRAINT uq_purchase_order_lines_po_id_line_no UNIQUE (po_id, line_no),
    CONSTRAINT uq_purchase_order_lines_po_id_sku UNIQUE (po_id, sku),
    CONSTRAINT ck_purchase_order_lines_quantities
        CHECK (ordered_quantity > 0 AND received_quantity >= 0),
    CONSTRAINT ck_purchase_order_lines_price CHECK (unit_price_snapshot >= 0)
);
