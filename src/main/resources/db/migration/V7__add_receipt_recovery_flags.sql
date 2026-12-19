ALTER TABLE purchase_orders
    ADD COLUMN receipt_retry_started BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN receipt_retry_unresolved BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN receipt_cancellation_pending BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_purchase_orders_receipt_recovery_flags CHECK (
        (NOT receipt_cancellation_pending OR receipt_retry_unresolved)
        AND (NOT receipt_retry_unresolved OR receipt_retry_started)
        AND (NOT receipt_retry_started OR (
            status = 'CONFIRMED'
            AND inventory_change_type IS NOT DISTINCT FROM 'PO_RECEIVE'
            AND inventory_request IS NOT NULL
        ))
    );
