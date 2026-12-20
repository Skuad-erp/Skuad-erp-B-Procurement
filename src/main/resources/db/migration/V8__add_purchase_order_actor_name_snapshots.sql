ALTER TABLE purchase_orders
    ADD COLUMN created_by_name_snapshot TEXT,
    ADD COLUMN confirmed_by_name_snapshot TEXT,
    ADD COLUMN received_by_name_snapshot TEXT;
